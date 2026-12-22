"""Runtime contract: an assembled Lingote serves Docker Registry v2 as Forja uses it.

Runs only when LINGOTE_RUNTIME_URL (REST origin, e.g. http://127.0.0.1:8081),
LINGOTE_REGISTRY (docker host, e.g. 127.0.0.1:5000) and NEXUS_ADMIN_PASSWORD are set.
It drives the real server and the real Docker CLI; nothing is mocked.
"""

import base64
import json
import os
import shutil
import subprocess
import time
import unittest
import urllib.error
import urllib.parse
import urllib.request
import uuid

URL = os.environ.get("LINGOTE_RUNTIME_URL")
REGISTRY = os.environ.get("LINGOTE_REGISTRY")
PASSWORD = os.environ.get("NEXUS_ADMIN_PASSWORD")
REPOSITORY = os.environ.get("LINGOTE_DOCKER_REPOSITORY", "lingote")


def call(method, url, body=None, user=("admin", PASSWORD), content_type="application/json"):
    data = None
    if body is not None:
        data = body if isinstance(body, bytes) else json.dumps(body).encode()
    request = urllib.request.Request(url, data=data, method=method)
    if user:
        token = base64.b64encode(f"{user[0]}:{user[1]}".encode()).decode()
        request.add_header("Authorization", f"Basic {token}")
    if data is not None:
        request.add_header("Content-Type", content_type)
    try:
        with urllib.request.urlopen(request, timeout=30) as response:
            return response.status, dict(response.headers), response.read()
    except urllib.error.HTTPError as error:
        return error.code, dict(error.headers), error.read()


def docker(*args, check=True):
    result = subprocess.run(["docker", *args], capture_output=True, text=True, timeout=300)
    if check and result.returncode:
        raise AssertionError(f"docker {' '.join(args)} failed: {result.stderr.strip()}")
    return result


@unittest.skipUnless(URL and REGISTRY and PASSWORD and shutil.which("docker"), "runtime not configured")
class DockerRegistryRuntimeTest(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        status, _, body = call("GET", f"{URL}/service/rest/v1/repositories/docker/hosted/{REPOSITORY}")
        if status == 404:
            status, _, body = call("POST", f"{URL}/service/rest/v1/repositories/docker/hosted", {
                "name": REPOSITORY,
                "online": True,
                "storage": {"blobStoreName": "default", "strictContentTypeValidation": True, "writePolicy": "ALLOW"},
                "docker": {"v1Enabled": False, "forceBasicAuth": True, "httpPort": 5000},
            })
            assert status == 201, f"create docker hosted repository: {status} {body[:300]!r}"
        else:
            assert status == 200, f"read docker hosted repository: {status} {body[:300]!r}"
        call("PUT", f"{URL}/service/rest/v1/security/anonymous",
             {"enabled": False, "userId": "anonymous", "realmName": "NexusAuthorizingRealm"})

    def test_ping_challenges_then_accepts_basic_credentials(self):
        status, headers, _ = call("GET", f"http://{REGISTRY}/v2/", user=None)
        self.assertEqual(401, status)
        self.assertIn("basic", headers.get("WWW-Authenticate", "").lower())
        status, headers, _ = call("GET", f"http://{REGISTRY}/v2/")
        self.assertEqual(200, status)
        self.assertEqual("registry/2.0", headers.get("Docker-Distribution-API-Version"))

    def test_forja_project_push_search_pull_delete(self):
        project = str(uuid.uuid4())
        image = f"{REGISTRY}/{project}/app:1.0"
        user = (f"forja-{project}", "S3cret-" + uuid.uuid4().hex)
        self._project_user(project, *user)

        docker("pull", "--quiet", "busybox:1.36")
        docker("tag", "busybox:1.36", image)
        login = subprocess.run(["docker", "login", REGISTRY, "-u", user[0], "--password-stdin"],
                               input=user[1], capture_output=True, text=True, timeout=60)
        self.assertEqual(0, login.returncode, login.stderr)
        try:
            docker("push", image)
            other = f"{REGISTRY}/{uuid.uuid4()}/app:1.0"
            docker("tag", image, other)
            self.assertNotEqual(0, docker("push", other, check=False).returncode,
                                "a project user must not push outside its project")

            components = self._search(f"{project}/app", 1)
            self.assertEqual(1, len(components), components)
            component = components[0]
            self.assertEqual("1.0", component["version"])
            manifest = next(a for a in component["assets"] if a["path"] == f"v2/{project}/app/manifests/1.0")
            digest = "sha256:" + manifest["checksum"]["sha256"]
            self.assertGreater(manifest["fileSize"], 0)
            self.assertTrue(manifest["lastModified"])

            status, headers, _ = call("HEAD", f"http://{REGISTRY}/v2/{project}/app/manifests/1.0", user=user)
            self.assertEqual(200, status)
            self.assertEqual(digest, headers.get("Docker-Content-Digest"))
            self.assertEqual(1, len(self._search(f"{project}/*", 1)))

            docker("rmi", image)
            docker("pull", image)
            docker("pull", f"{REGISTRY}/{project}/app@{digest}")

            status, _, body = call("DELETE", f"{URL}/service/rest/v1/components/"
                                   + urllib.parse.quote(component["id"], safe=""))
            self.assertEqual(204, status, body[:300])
            self.assertEqual([], self._search(f"{project}/app", 0))
            status, _, _ = call("GET", f"http://{REGISTRY}/v2/{project}/app/manifests/1.0", user=user)
            self.assertEqual(404, status)
        finally:
            docker("logout", REGISTRY, check=False)
            docker("rmi", image, check=False)

    def _search(self, name, count):
        """The search items for `name`, waiting for the index to reach `count`."""
        query = urllib.parse.urlencode({"repository": REPOSITORY, "name": name})
        for _ in range(30):
            status, _, body = call("GET", f"{URL}/service/rest/v1/search?{query}")
            self.assertEqual(200, status, body[:300])
            items = json.loads(body)["items"]
            if len(items) == count:
                break
            time.sleep(1)
        return items

    def _project_user(self, project, user_id, secret):
        """The same security objects Forja's issueCredential creates."""
        security = f"{URL}/service/rest/v1/security"
        login = f"{user_id}-login"
        for name, expression in ((user_id, f'format == "docker" and path =^ "/v2/{project}/"'),
                                 (login, 'format == "docker" and path == "/v2/"')):
            status, _, body = call("POST", f"{security}/content-selectors",
                                   {"name": name, "description": name, "expression": expression})
            self.assertIn(status, (200, 204), body[:300])
        for name, actions in ((user_id, ["BROWSE", "READ", "EDIT", "ADD"]), (login, ["READ"])):
            status, _, body = call("POST", f"{security}/privileges/repository-content-selector", {
                "name": name, "description": name, "actions": actions, "format": "docker",
                "repository": REPOSITORY, "contentSelector": name})
            self.assertIn(status, (200, 201, 204), body[:300])
        status, _, body = call("POST", f"{security}/roles", {
            "id": user_id, "name": user_id, "description": user_id, "privileges": [user_id, login], "roles": []})
        self.assertEqual(200, status, body[:300])
        status, _, body = call("POST", f"{security}/users", {
            "userId": user_id, "firstName": "Forja", "lastName": project,
            "emailAddress": f"{user_id}@forja.invalid", "source": "default", "status": "active",
            "roles": [user_id], "password": secret})
        self.assertEqual(200, status, body[:300])


if __name__ == "__main__":
    unittest.main()
