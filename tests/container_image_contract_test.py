"""Contracts for the packaging-only OCI image and its release workflow."""

from pathlib import Path
import unittest


ROOT = Path(__file__).resolve().parents[1]
DOCKERFILE = ROOT / "packaging" / "oci" / "Dockerfile"
WORKFLOW = ROOT / ".github" / "workflows" / "container-image.yml"


class ContainerImageContractTest(unittest.TestCase):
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
