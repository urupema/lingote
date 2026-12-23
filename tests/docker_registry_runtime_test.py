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
        assert status == 200, f"registry-bootstrap must create the hosted repository: {status} {body[:300]!r}"

    def test_ping_challenges_then_accepts_basic_credentials(self):
        status, headers, _ = call("GET", f"http://{REGISTRY}/v2/", user=None)
        self.assertEqual(401, status)
        self.assertIn("basic", headers.get("WWW-Authenticate", "").lower())
        status, headers, _ = call("GET", f"http://{REGISTRY}/v2/")
        self.assertEqual(200, status)
        self.assertEqual("registry/2.0", headers.get("Docker-Distribution-API-Version"))

    def test_anonymous_access_does_not_open_a_registry_that_forces_basic_auth(self):
        anonymous = f"{URL}/service/rest/v1/security/anonymous"
        status, _, body = call("GET", anonymous)
        self.assertEqual(200, status, body[:300])
        before = json.loads(body)
        status, _, body = call("PUT", anonymous, {**before, "enabled": True})
        self.assertEqual(200, status, body[:300])
        try:
            for url in (f"http://{REGISTRY}/v2/", f"http://{REGISTRY}/v2/any/app/manifests/1.0",
                        f"{URL}/repository/{REPOSITORY}/v2/"):
                status, headers, _ = call("GET", url, user=None)
                self.assertEqual(401, status, url)
                self.assertIn("basic", headers.get("WWW-Authenticate", "").lower())
        finally:
            status, _, body = call("PUT", anonymous, before)
            self.assertEqual(200, status, body[:300])

    def test_an_upload_session_is_unknown_to_other_images(self):
        mine, other = (f"http://{REGISTRY}/v2/{uuid.uuid4()}/app/blobs/uploads/" for _ in range(2))
        status, headers, _ = call("POST", mine, b"")
        self.assertEqual(202, status)
        session = headers["Docker-Upload-UUID"]
        self.assertEqual(404, call("PATCH", other + session, b"x", content_type="application/octet-stream")[0])
        self.assertEqual(404, call("DELETE", other + session)[0])
        self.assertEqual(204, call("GET", mine + session)[0])
        self.assertEqual(204, call("DELETE", mine + session)[0])

    def test_encoded_names_reach_the_application_but_hidden_traversal_does_not(self):
        roles = f"{URL}/service/rest/v1/security/roles/"
        for name in ("no%2Fsuch", "no%25such"):
            self.assertEqual(404, call("GET", roles + name)[0], name)
        self.assertEqual(400, call("GET", f"{URL}/repository/{REPOSITORY}/%2e%2e/{REPOSITORY}/v2/")[0])
        self.assertEqual(404, call("GET", f"http://{REGISTRY}/v2/a%2Fb/tags/list")[0])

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
