"""Runtime contracts for the npm and PyPI repository formats.

Runs against a disposable Lingote instance when LINGOTE_RUNTIME_URL and
NEXUS_ADMIN_PASSWORD are set. Repository names are unique to each test run.
"""

import base64
import csv
import hashlib
import io
import json
import os
import pathlib
import subprocess
import tempfile
import urllib.error
import urllib.parse
import urllib.request
import unittest
import uuid
import zipfile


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


def create_proxy_repository(name, remote_url, format_name="npm"):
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
        f"{URL}/service/rest/v1/repositories/{format_name}/proxy",
        data=json.dumps(payload).encode(),
        method="POST",
        headers={"Authorization": f"Basic {token}", "Content-Type": "application/json"},
    )
    try:
        with urllib.request.urlopen(request, timeout=30) as response:
            return response.status, response.read()
    except urllib.error.HTTPError as error:
        return error.code, error.read()


def create_group_repository(name, members, format_name="npm"):
    payload = {
        "name": name,
        "online": True,
        "storage": {"blobStoreName": "default", "strictContentTypeValidation": True},
        "group": {"memberNames": members},
    }
    token = base64.b64encode(f"admin:{PASSWORD}".encode()).decode()
    request = urllib.request.Request(
        f"{URL}/service/rest/v1/repositories/{format_name}/group",
        data=json.dumps(payload).encode(),
        method="POST",
        headers={"Authorization": f"Basic {token}", "Content-Type": "application/json"},
    )
    try:
        with urllib.request.urlopen(request, timeout=30) as response:
            return response.status, response.read()
    except urllib.error.HTTPError as error:
        return error.code, error.read()


def wheel_bytes():
    """Create a small valid pure-Python wheel without build-time dependencies."""
    distribution = "lingote_contract"
    version = "1.0.0"
    dist_info = f"{distribution}-{version}.dist-info"
    entries = {
        "lingote_contract/__init__.py": "VALUE = 'installed from Lingote'\n".encode(),
        f"{dist_info}/METADATA": (
            "Metadata-Version: 2.1\nName: lingote-contract\nVersion: 1.0.0\n\n"
        ).encode(),
        f"{dist_info}/WHEEL": (
            "Wheel-Version: 1.0\nGenerator: Lingote runtime contract\n"
            "Root-Is-Purelib: true\nTag: py3-none-any\n"
        ).encode(),
    }
    record = io.StringIO(newline="")
    writer = csv.writer(record, lineterminator="\n")
    for name, data in entries.items():
        digest = base64.urlsafe_b64encode(hashlib.sha256(data).digest()).decode().rstrip("=")
        writer.writerow((name, f"sha256={digest}", len(data)))
    writer.writerow((f"{dist_info}/RECORD", "", ""))
    entries[f"{dist_info}/RECORD"] = record.getvalue().encode()

    output = io.BytesIO()
    filename = f"{distribution}-{version}-py3-none-any.whl"
    with zipfile.ZipFile(output, "w", zipfile.ZIP_DEFLATED) as archive:
        for name, data in entries.items():
            archive.writestr(name, data)
    return filename, output.getvalue()


def upload_wheel(repository, filename, wheel):
    boundary = f"lingote-{uuid.uuid4().hex}"
    fields = {
        ":action": "file_upload",
        "name": "lingote-contract",
        "version": "1.0.0",
        "filetype": "bdist_wheel",
        "pyversion": "py3",
        "md5_digest": hashlib.md5(wheel).hexdigest(),
    }
    body = bytearray()
    for field, value in fields.items():
        body.extend(
            f"--{boundary}\r\nContent-Disposition: form-data; name=\"{field}\"\r\n\r\n{value}\r\n".encode()
        )
    body.extend(
        f"--{boundary}\r\nContent-Disposition: form-data; name=\"content\"; filename=\"{filename}\"\r\n"
        "Content-Type: application/octet-stream\r\n\r\n".encode()
    )
    body.extend(wheel)
    body.extend(f"\r\n--{boundary}--\r\n".encode())
    token = base64.b64encode(f"admin:{PASSWORD}".encode()).decode()
    request = urllib.request.Request(
        f"{URL}/repository/{repository}/",
        data=body,
        method="POST",
        headers={
            "Authorization": f"Basic {token}",
            "Content-Type": f"multipart/form-data; boundary={boundary}",
        },
    )
    try:
        with urllib.request.urlopen(request, timeout=60) as response:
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
            self.fail("PyPI recipe is missing from the Lingote image")
        self.assertIn(status, (200, 201, 204), f"{name}: HTTP {status}: {body[:500]!r}")

    def test_pypi_wheel_can_be_uploaded_and_installed_from_group(self):
        hosted, status, body = create_hosted_repository("pypi")
        self.assertIn(status, (200, 201, 204), f"{hosted}: HTTP {status}: {body[:500]!r}")
        filename, wheel = wheel_bytes()
        status, body = upload_wheel(hosted, filename, wheel)
        self.assertIn(status, (200, 201, 204), f"{hosted}: upload HTTP {status}: {body[:1000]!r}")

        group = f"contract-pypi-group-{uuid.uuid4().hex[:12]}"
        status, body = create_group_repository(group, [hosted], "pypi")
        self.assertIn(status, (200, 201, 204), f"{group}: HTTP {status}: {body[:500]!r}")

        credentials = f"admin:{urllib.parse.quote(PASSWORD, safe='')}"
        index = f"{URL}/repository/{group}/simple/"
        authenticated_index = index.replace("://", f"://{credentials}@", 1)
        with tempfile.TemporaryDirectory(prefix="lingote-pypi-target-") as target:
            result = subprocess.run(
                [
                    "python3", "-m", "pip", "install", "--disable-pip-version-check", "--no-deps",
                    "--no-cache-dir", "--target", target, "--index-url", authenticated_index,
                    "lingote-contract==1.0.0",
                ],
                capture_output=True,
                text=True,
                timeout=120,
            )
            self.assertEqual(
                0, result.returncode,
                f"pip install failed\n{result.stdout[-2000:]}\n{result.stderr[-2000:]}",
            )
            installed = pathlib.Path(target) / "lingote_contract" / "__init__.py"
            self.assertIn("installed from Lingote", installed.read_text())

    def test_npm_proxy_and_group_repositories_can_be_created(self):
        proxy = f"contract-npm-proxy-{uuid.uuid4().hex[:12]}"
        status, body = create_proxy_repository(proxy, "https://registry.npmjs.org")
        self.assertIn(status, (200, 201, 204), f"{proxy}: HTTP {status}: {body[:500]!r}")
        group = f"contract-npm-group-{uuid.uuid4().hex[:12]}"
        status, body = create_group_repository(group, [proxy])
        self.assertIn(status, (200, 201, 204), f"{group}: HTTP {status}: {body[:500]!r}")

    def test_pypi_proxy_and_group_repositories_can_be_created(self):
        proxy = f"contract-pypi-proxy-{uuid.uuid4().hex[:12]}"
        status, body = create_proxy_repository(proxy, "https://pypi.org/", "pypi")
        self.assertIn(status, (200, 201, 204), f"{proxy}: HTTP {status}: {body[:500]!r}")
        group = f"contract-pypi-public-{uuid.uuid4().hex[:12]}"
        status, body = create_group_repository(group, [proxy], "pypi")
        self.assertIn(status, (200, 201, 204), f"{group}: HTTP {status}: {body[:500]!r}")
        credentials = f"admin:{urllib.parse.quote(PASSWORD, safe='')}"
        index = f"{URL}/repository/{group}/simple/"
        authenticated_index = index.replace("://", f"://{credentials}@", 1)
        result = subprocess.run(
            [
                "python3", "-m", "pip", "index", "versions", "pip", "--disable-pip-version-check",
                "--index-url", authenticated_index,
            ],
            capture_output=True,
            text=True,
            timeout=120,
        )
        self.assertEqual(
            0, result.returncode,
            f"pip proxy lookup failed\n{result.stdout[:1200]}\n{result.stderr[-1200:]}",
        )
        self.assertIn("pip (", result.stdout)


if __name__ == "__main__":
    unittest.main()
