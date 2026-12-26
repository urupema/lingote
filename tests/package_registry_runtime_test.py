"""Runtime contracts for the npm and PyPI repository formats.

Runs against a disposable Lingote instance when LINGOTE_RUNTIME_URL and
NEXUS_ADMIN_PASSWORD are set. Repository names are unique to each test run.
"""

import base64
import json
import os
import urllib.error
import urllib.parse
import urllib.request
import unittest
import uuid


URL = os.environ.get("LINGOTE_RUNTIME_URL")
PASSWORD = os.environ.get("NEXUS_ADMIN_PASSWORD")


def create_hosted_repository(format_name):
    name = f"contract-{format_name}-{uuid.uuid4().hex[:12]}"
    payload = {
        "name": name,
        "online": True,
        "storage": {
            "blobStoreName": "default",
            "strictContentTypeValidation": True,
            "writePolicy": "ALLOW",
        },
        "component": {"proprietaryComponents": False},
    }
    token = base64.b64encode(f"admin:{PASSWORD}".encode()).decode()
    request = urllib.request.Request(
        f"{URL}/service/rest/v1/repositories/{format_name}/hosted",
        data=json.dumps(payload).encode(),
        method="POST",
        headers={"Authorization": f"Basic {token}", "Content-Type": "application/json"},
    )
    try:
        with urllib.request.urlopen(request, timeout=30) as response:
            return name, response.status, response.read()
    except urllib.error.HTTPError as error:
        return name, error.code, error.read()


def create_proxy_repository(name, remote_url):
    payload = {
        "name": name,
        "online": True,
        "storage": {"blobStoreName": "default", "strictContentTypeValidation": True},
        "proxy": {"remoteUrl": remote_url, "contentMaxAge": 1440, "metadataMaxAge": 1440},
        "negativeCache": {"enabled": True, "timeToLive": 1440},
        "httpClient": {"blocked": False, "autoBlock": True},
    }
    token = base64.b64encode(f"admin:{PASSWORD}".encode()).decode()
    request = urllib.request.Request(
        f"{URL}/service/rest/v1/repositories/npm/proxy",
        data=json.dumps(payload).encode(),
        method="POST",
        headers={"Authorization": f"Basic {token}", "Content-Type": "application/json"},
    )
    try:
        with urllib.request.urlopen(request, timeout=30) as response:
            return response.status, response.read()
    except urllib.error.HTTPError as error:
        return error.code, error.read()


def create_group_repository(name, members):
    payload = {
        "name": name,
        "online": True,
        "storage": {"blobStoreName": "default", "strictContentTypeValidation": True},
        "group": {"memberNames": members},
    }
    token = base64.b64encode(f"admin:{PASSWORD}".encode()).decode()
    request = urllib.request.Request(
        f"{URL}/service/rest/v1/repositories/npm/group",
        data=json.dumps(payload).encode(),
        method="POST",
        headers={"Authorization": f"Basic {token}", "Content-Type": "application/json"},
    )
    try:
        with urllib.request.urlopen(request, timeout=30) as response:
            return response.status, response.read()
    except urllib.error.HTTPError as error:
        return error.code, error.read()


@unittest.skipUnless(URL and PASSWORD, "Lingote runtime is not configured")
class PackageRegistryRuntimeTest(unittest.TestCase):
    def test_npm_hosted_repository_can_be_created(self):
        name, status, body = create_hosted_repository("npm")
        self.assertIn(status, (200, 201, 204), f"{name}: HTTP {status}: {body[:500]!r}")

    def test_npm_publish_attachment_can_be_installed(self):
        repository, status, body = create_hosted_repository("npm")
        self.assertIn(status, (200, 201, 204), f"{repository}: HTTP {status}: {body[:500]!r}")
        scope = f"contract-{uuid.uuid4().hex[:8]}"
        package_name = f"@{scope}/contract-package"
        attachment_name = f"@{scope}/contract-package-1.0.0.tgz"
        tarball = b"\x1f\x8b\x08lingote-npm-runtime-contract"
        package = {
            "name": package_name,
            "versions": {
                "1.0.0": {
                    "name": package_name,
                    "version": "1.0.0",
                    "dist": {"tarball": f"{URL}/repository/{repository}/{package_name}/-/" + attachment_name},
                }
            },
            "_attachments": {
                attachment_name: {
                    "content_type": "application/octet-stream",
                    "data": base64.b64encode(tarball).decode(),
                    "length": len(tarball),
                }
            },
        }
        token = base64.b64encode(f"admin:{PASSWORD}".encode()).decode()
        metadata_request = urllib.request.Request(
            f"{URL}/repository/{repository}/{urllib.parse.quote(package_name, safe='@')}",
            data=json.dumps(package).encode(),
            method="PUT",
            headers={"Authorization": f"Basic {token}", "Content-Type": "application/json"},
        )
        try:
            with urllib.request.urlopen(metadata_request, timeout=30) as response:
                self.assertIn(response.status, (200, 201, 204))
        except urllib.error.HTTPError as error:
            self.fail(f"npm publish returned HTTP {error.code}: {error.read()[:500]!r}")

        tarball_request = urllib.request.Request(
            f"{URL}/repository/{repository}/{package_name}/-/{attachment_name}",
            headers={"Authorization": f"Basic {token}"},
        )
        with urllib.request.urlopen(tarball_request, timeout=30) as response:
            self.assertEqual(tarball, response.read())

        metadata_request = urllib.request.Request(
            f"{URL}/repository/{repository}/{urllib.parse.quote(package_name, safe='@')}",
            headers={"Authorization": f"Basic {token}"},
        )
        with urllib.request.urlopen(metadata_request, timeout=30) as response:
            stored = json.load(response)
        self.assertNotIn("_attachments", stored)
        self.assertEqual("1.0.0", stored["versions"]["1.0.0"]["version"])

    def test_pypi_hosted_repository_can_be_created(self):
        name, status, body = create_hosted_repository("pypi")
        if status == 404:
            self.skipTest("PyPI module is not implemented in this Lingote image")
        self.assertIn(status, (200, 201, 204), f"{name}: HTTP {status}: {body[:500]!r}")

    def test_npm_proxy_and_group_repositories_can_be_created(self):
        proxy = f"contract-npm-proxy-{uuid.uuid4().hex[:12]}"
        status, body = create_proxy_repository(proxy, "https://registry.npmjs.org")
        self.assertIn(status, (200, 201, 204), f"{proxy}: HTTP {status}: {body[:500]!r}")
        group = f"contract-npm-group-{uuid.uuid4().hex[:12]}"
        status, body = create_group_repository(group, [proxy])
        self.assertIn(status, (200, 201, 204), f"{group}: HTTP {status}: {body[:500]!r}")


if __name__ == "__main__":
    unittest.main()
