"""Contracts for the packaging-only OCI image and its release workflow."""

from pathlib import Path
import os
import subprocess
import tempfile
import unittest


ROOT = Path(__file__).resolve().parents[1]
DOCKERFILE = ROOT / "packaging" / "oci" / "Dockerfile"
WORKFLOW = ROOT / ".github" / "workflows" / "container-image.yml"
BOOTSTRAP = ROOT / "packaging" / "oci" / "registry-bootstrap.sh"
COMPOSE = ROOT / "compose.yaml"
PREPARE_CONTEXT = ROOT / "packaging" / "oci" / "prepare-compose-context.sh"
JETTY_HTTP = (
    ROOT
    / "assemblies"
    / "lingote-base-overlay"
    / "src"
    / "main"
    / "resources"
    / "overlay"
    / "etc"
    / "jetty"
    / "jetty-http.xml"
)


class ContainerImageContractTest(unittest.TestCase):
    def test_docker_connector_allows_time_for_large_blob_commit(self):
        content = JETTY_HTTP.read_text()
        docker_connector = content.split('<New id="dockerConnector"', 1)[1]
        self.assertIn(
            '<Property name="lingote.docker.http.timeout" default="1800000"/>',
            docker_connector,
        )
        self.assertNotIn('name="jetty.http.timeout"', docker_connector)
        self.assertIn(
            '<Property name="jetty.http.timeout" default="30000"/>',
            content.split('<New id="dockerConnector"', 1)[0],
        )

    def test_dockerfile_packages_only_the_assembled_template_zip(self):
        self.assertTrue(DOCKERFILE.is_file(), "OCI Dockerfile is missing")
        content = DOCKERFILE.read_text()
        self.assertIn("lingote-base-template-", content)
        self.assertIn(".zip", content)
        # Packaging only: no source build inside the image.
        for forbidden in ("mvnw", "mvn ", "yarn", "COPY . "):
            self.assertNotIn(forbidden, content)

    def test_dockerfile_preserves_license_and_notice(self):
        content = DOCKERFILE.read_text()
        self.assertIn("OSS-LICENSE.txt", content)
        self.assertIn("NOTICE.txt", content)

    def test_dockerfile_runs_unprivileged_with_external_data_dir(self):
        content = DOCKERFILE.read_text()
        self.assertIn("USER 200", content)
        self.assertIn("VOLUME", content)
        self.assertIn("EXPOSE 8081", content)

    def test_dockerfile_runs_without_interactive_console(self):
        # `run` starts the local console, which shuts down on closed stdin.
        content = DOCKERFILE.read_text()
        self.assertIn('ENTRYPOINT ["/opt/lingote/bin/nexus", "server"]', content)

    def test_runtime_stage_applies_os_fixes_and_drops_unused_tools(self):
        # Trivy image scan: pick up published Ubuntu fixes and remove tools the
        # runtime never calls (curl stays for the HEALTHCHECK and bootstrap).
        content = DOCKERFILE.read_text()
        runtime = content[content.rindex("FROM "):]
        self.assertIn("apt-get upgrade -y", runtime)
        self.assertIn("apt-get purge -y --auto-remove", runtime)
        for package in ("wget", "gnupg", "dirmngr", "gpg-agent", "keyboxd"):
            self.assertIn(package, runtime)

    def test_dockerfile_healthcheck_probes_unauthenticated_status_endpoint(self):
        # Trivy DS-0026: the runtime image must declare a real HEALTHCHECK.
        # /service/rest/v1/status returns 200 only when Nexus can serve reads,
        # and needs no credentials (anonymous access is disabled by bootstrap).
        lines = [l.strip() for l in DOCKERFILE.read_text().splitlines()]
        healthchecks = [l for l in lines if l.startswith("HEALTHCHECK")]
        self.assertEqual(1, len(healthchecks), "exactly one HEALTHCHECK expected")
        check = healthchecks[0]
        self.assertNotIn("NONE", check)
        self.assertIn("--start-period=", check)
        self.assertIn("curl --fail --silent", check)
        self.assertIn("http://localhost:8081/service/rest/v1/status", check)
        # It must apply to the runtime stage, not only the unpack stage.
        self.assertGreater(lines.index(check), max(i for i, l in enumerate(lines) if l.startswith("FROM ")))

    def test_compose_runs_the_image_with_persistent_data_and_both_ports(self):
        self.assertTrue(COMPOSE.is_file(), "root Compose file is missing")
        content = COMPOSE.read_text()
        self.assertIn("lingote-nexus-oss:local", content)
        self.assertIn("./target/image-context", content)
        self.assertIn("${LINGOTE_HTTP_PORT:-8081}:8081", content)
        self.assertIn("${LINGOTE_DOCKER_PORT:-5000}:5000", content)
        self.assertIn("lingote-data:/lingote-data", content)
        self.assertIn("/service/rest/v1/status", content)
        self.assertIn("stop_grace_period: 120s", content)
        self.assertIn('user: "200:200"', content)

    def test_compose_context_helper_builds_or_reuses_one_assembly_zip(self):
        self.assertTrue(PREPARE_CONTEXT.is_file(), "Compose context helper is missing")
        self.assertTrue(os.access(PREPARE_CONTEXT, os.X_OK), "Compose context helper must be executable")
        content = PREPARE_CONTEXT.read_text()
        self.assertIn('"$(dirname -- "$0")/../.."', content)
        self.assertIn("assemblies/lingote-base-template", content)
        self.assertIn("-DskipTests", content)
        self.assertIn("registry-bootstrap.sh", content)
        self.assertIn("target/image-context", content)

    def test_compose_context_helper_rebuilds_a_stale_assembly(self):
        with tempfile.TemporaryDirectory() as temporary:
            root = Path(temporary)
            helper = root / "packaging/oci/prepare-compose-context.sh"
            helper.parent.mkdir(parents=True)
            helper.write_text(PREPARE_CONTEXT.read_text())
            helper.chmod(0o755)
            (helper.parent / "Dockerfile").write_text("FROM scratch\n")
            (helper.parent / "registry-bootstrap.sh").write_text("#!/bin/sh\nexit 0\n")
            assembly_dir = root / "assemblies/lingote-base-template/target"
            assembly_dir.mkdir(parents=True)
            archive = assembly_dir / "lingote-base-template-test.zip"
            archive.write_bytes(b"stale assembly")
            source = root / "plugins/example/src/main/java/Example.java"
            source.parent.mkdir(parents=True)
            source.write_text("newer source")
            build_log = root / "build.log"
            maven = root / "mvnw"
            maven.write_text(
                "#!/bin/sh\n"
                "printf '%s\\n' \"$*\" > \"$BUILD_LOG\"\n"
                "touch \"$ASSEMBLY_ARCHIVE\"\n"
            )
            maven.chmod(0o755)
            env = os.environ | {
                "ASSEMBLY_ARCHIVE": str(archive),
                "BUILD_LOG": str(build_log),
            }

            result = subprocess.run([str(helper)], env=env, capture_output=True, text=True, check=False)

            self.assertEqual(0, result.returncode, result.stderr)
            self.assertTrue(build_log.exists(), "a newer Maven source must trigger assembly rebuild")
            self.assertIn("-pl assemblies/lingote-base-template -am", build_log.read_text())

    def test_registry_bootstrap_is_bundled_for_the_cluster_job(self):
        self.assertTrue(BOOTSTRAP.is_file(), "registry bootstrap script is missing")
        dockerfile = DOCKERFILE.read_text()
        workflow = WORKFLOW.read_text()
        self.assertIn("curl", dockerfile)
        self.assertIn("registry-bootstrap.sh", dockerfile)
        self.assertIn("cp packaging/oci/registry-bootstrap.sh image-context/", workflow)

    def test_registry_bootstrap_creates_the_hosted_repository_with_basic_auth(self):
        self.assertTrue(BOOTSTRAP.is_file(), "registry bootstrap script is missing")
        script = BOOTSTRAP.read_text()
        self.assertIn("/service/rest/v1/repositories", script)
        self.assertIn("ensure_repository docker/hosted lingote", script)
        # Lingote's registry authenticates Docker clients with Basic over the
        # Nexus realms; there is no DockerToken realm to activate.
        self.assertNotIn("DockerToken", script)
        self.assertIn('"forceBasicAuth": true', script)
        self.assertIn('"httpPort": 5000', script)
        self.assertIn('ensure_optional_repository npm/proxy npm-proxy', script)
        self.assertIn('ensure_optional_repository npm/group npm-public', script)
        self.assertIn('https://registry.npmjs.org/', script)
        self.assertIn('ensure_optional_repository pypi/proxy pypi-proxy', script)
        self.assertIn('ensure_optional_repository pypi/group pypi-public', script)
        self.assertIn('https://pypi.org/', script)
        self.assertIn("/service/rest/v1/security/anonymous", script)
        self.assertIn('"enabled": false', script)

    def test_registry_bootstrap_creates_missing_repository_after_nexus_is_ready(self):
        self.assertTrue(BOOTSTRAP.is_file(), "registry bootstrap script is missing")
        with tempfile.TemporaryDirectory() as temporary:
            tool_dir = Path(temporary) / "bin"
            tool_dir.mkdir()
            call_log = Path(temporary) / "curl.log"
            curl = tool_dir / "curl"
            curl.write_text(
                "#!/bin/sh\n"
                "printf '%s\\n' \"$*\" >> \"$CURL_LOG\"\n"
                "case \"$*\" in\n"
                "  *'/service/rest/v1/repositories/'*) printf 404 ;;\n"
                "esac\n"
            )
            curl.chmod(0o755)
            env = os.environ | {
                "PATH": f"{tool_dir}:{os.environ['PATH']}",
                "CURL_LOG": str(call_log),
                "NEXUS_ADMIN_PASSWORD": "test-password-not-for-logs",
            }
            result = subprocess.run([str(BOOTSTRAP)], env=env, capture_output=True, text=True, check=False)

            self.assertEqual(0, result.returncode, result.stderr)
            self.assertNotIn(env["NEXUS_ADMIN_PASSWORD"], result.stdout + result.stderr)
            calls = call_log.read_text()
            self.assertIn("/service/rest/v1/repositories", calls)
            self.assertIn("--request POST", calls)
            self.assertIn("/service/rest/v1/repositories/docker/hosted", calls)
            self.assertNotIn("/service/rest/v1/security/realms/active", calls)

    def test_registry_bootstrap_skips_optional_formats_when_recipe_is_missing(self):
        self.assertTrue(BOOTSTRAP.is_file(), "registry bootstrap script is missing")
        with tempfile.TemporaryDirectory() as temporary:
            tool_dir = Path(temporary) / "bin"
            tool_dir.mkdir()
            call_log = Path(temporary) / "curl.log"
            curl = tool_dir / "curl"
            curl.write_text(
                "#!/bin/sh\n"
                "printf '%s\\n' \"$*\" >> \"$CURL_LOG\"\n"
                "case \"$*\" in\n"
                "  *'/service/rest/v1/repositories/'*) printf 404 ;;\n"
                "esac\n"
            )
            curl.chmod(0o755)
            env = os.environ | {
                "PATH": f"{tool_dir}:{os.environ['PATH']}",
                "CURL_LOG": str(call_log),
                "NEXUS_ADMIN_PASSWORD": "test-password-not-for-logs",
            }
            result = subprocess.run([str(BOOTSTRAP)], env=env, capture_output=True, text=True, check=False)

            self.assertEqual(0, result.returncode, result.stderr)
            self.assertIn("npm hosted repository recipe is unavailable; skipping", result.stdout)
            self.assertIn("pypi hosted repository recipe is unavailable; skipping", result.stdout)

    def test_registry_bootstrap_fails_on_bad_optional_repository_configuration(self):
        self.assertTrue(BOOTSTRAP.is_file(), "registry bootstrap script is missing")
        with tempfile.TemporaryDirectory() as temporary:
            tool_dir = Path(temporary) / "bin"
            tool_dir.mkdir()
            curl = tool_dir / "curl"
            curl.write_text(
                "#!/bin/sh\n"
                "case \"$*\" in\n"
                "  *'--request POST'*'/repositories/npm/proxy'*) printf 400 ;;\n"
                "  *'/service/rest/v1/repositories/'*) printf 404 ;;\n"
                "esac\n"
            )
            curl.chmod(0o755)
            env = os.environ | {
                "PATH": f"{tool_dir}:{os.environ['PATH']}",
                "NEXUS_ADMIN_PASSWORD": "test-password-not-for-logs",
            }
            result = subprocess.run([str(BOOTSTRAP)], env=env, capture_output=True, text=True, check=False)

            self.assertNotEqual(0, result.returncode)
            self.assertIn("could not create npm-proxy repository (HTTP 400)", result.stderr)

    def test_registry_bootstrap_requires_password_without_echoing_it(self):
        self.assertTrue(BOOTSTRAP.is_file(), "registry bootstrap script is missing")
        env = os.environ.copy()
        env.pop("NEXUS_ADMIN_PASSWORD", None)
        result = subprocess.run([str(BOOTSTRAP)], env=env, capture_output=True, text=True, check=False)
        self.assertNotEqual(0, result.returncode)
        self.assertNotIn("NEXUS_ADMIN_PASSWORD", result.stdout + result.stderr)

    def test_registry_bootstrap_replaces_generated_admin_password_with_managed_password(self):
        with tempfile.TemporaryDirectory() as temporary:
            tool_dir = Path(temporary) / "bin"
            tool_dir.mkdir()
            call_log = Path(temporary) / "curl.log"
            curl = tool_dir / "curl"
            curl.write_text(
                "#!/bin/sh\n"
                "printf '%s\\n' \"$*\" >> \"$CURL_LOG\"\n"
                "case \"$*\" in\n"
                "  *'/service/rest/v1/repositories/'*) printf 404 ;;\n"
                "esac\n"
            )
            curl.chmod(0o755)
            env = os.environ | {
                "PATH": f"{tool_dir}:{os.environ['PATH']}",
                "CURL_LOG": str(call_log),
                "NEXUS_INITIAL_ADMIN_PASSWORD": "generated-password",
                "NEXUS_ADMIN_PASSWORD": "managed-password",
            }
            result = subprocess.run([str(BOOTSTRAP)], env=env, capture_output=True, text=True, check=False)

            self.assertEqual(0, result.returncode, result.stderr)
            self.assertNotIn("managed-password", result.stdout + result.stderr + call_log.read_text())
            self.assertIn("/security/users/admin/change-password", call_log.read_text())
            self.assertNotIn("generated-password", call_log.read_text())

    def test_registry_bootstrap_updates_an_existing_repository(self):
        self.assertTrue(BOOTSTRAP.is_file(), "registry bootstrap script is missing")
        with tempfile.TemporaryDirectory() as temporary:
            tool_dir = Path(temporary) / "bin"
            tool_dir.mkdir()
            call_log = Path(temporary) / "curl.log"
            curl = tool_dir / "curl"
            curl.write_text(
                "#!/bin/sh\n"
                "printf '%s\\n' \"$*\" >> \"$CURL_LOG\"\n"
                "case \"$*\" in\n"
                "  *'/repositories/docker/hosted/lingote'*) printf 200 ;;\n"
                "  *'/service/rest/v1/repositories/'*) printf 404 ;;\n"
                "esac\n"
            )
            curl.chmod(0o755)
            env = os.environ | {
                "PATH": f"{tool_dir}:{os.environ['PATH']}",
                "CURL_LOG": str(call_log),
                "NEXUS_ADMIN_PASSWORD": "test-password-not-for-logs",
            }
            result = subprocess.run([str(BOOTSTRAP)], env=env, capture_output=True, text=True, check=False)

            self.assertEqual(0, result.returncode, result.stderr)
            calls = call_log.read_text()
            self.assertIn("--request PUT", calls)
            self.assertIn("/service/rest/v1/repositories/docker/hosted/lingote", calls)
            self.assertIn("--request POST", calls)
            self.assertIn("/service/rest/v1/repositories/npm/proxy", calls)

    def test_workflow_publishes_only_from_manual_main_dispatch_with_valid_tag(self):
        self.assertTrue(WORKFLOW.is_file(), "container image workflow is missing")
        content = WORKFLOW.read_text()
        self.assertIn("release:", content)
        self.assertIn("types: [published]", content)
        self.assertIn("workflow_dispatch:", content)
        self.assertIn("image_tag:", content)
        self.assertIn("-pl assemblies/lingote-base-template -am", content)
        self.assertIn("docker build", content)
        self.assertIn("packaging/oci/Dockerfile", content)
        self.assertIn("id-token: write", content)
        self.assertIn("urupema-lingote-push", content)
        self.assertIn("aws ecr get-login-password", content)
        self.assertIn("docker push", content)
        self.assertIn("refs/heads/main", content)
        self.assertIn("invalid ECR tag", content)

    def test_workflow_publishes_main_pushes_with_a_commit_immutable_tag(self):
        content = WORKFLOW.read_text()
        self.assertRegex(content, r"(?ms)^  push:\n    branches: \[main\]")
        self.assertIn("github.event_name == 'push'", content)
        self.assertIn("format('main-{0}-{1}', github.run_number, github.sha)", content)
        self.assertIn("LINGOTE_REGISTRY=127.0.0.1:15000", content)
        self.assertIn("tests/docker_registry_runtime_test.py", content)
        self.assertIn("/opt/lingote/bin/registry-bootstrap", content)
        self.assertLess(content.index("/opt/lingote/bin/registry-bootstrap"), content.index("tests/docker_registry_runtime_test.py"))
        self.assertIn("refs/heads/main", content)

    def test_workflow_checks_the_registry_api_before_saving_the_image(self):
        content = WORKFLOW.read_text()
        self.assertIn("/service/rest/v1/status", content)
        self.assertIn("docker logs", content)
        self.assertLess(content.index("/service/rest/v1/status"), content.index("docker save"))

    def test_workflow_is_read_only(self):
        content = WORKFLOW.read_text()
        self.assertIn("permissions:", content)
        self.assertIn("contents: read", content)


if __name__ == "__main__":
    unittest.main()
