"""Contracts for the repository's CI and security workflows."""

from pathlib import Path
import unittest


ROOT = Path(__file__).resolve().parents[1]
WORKFLOWS = ROOT / ".github" / "workflows"


class AutomationContractTest(unittest.TestCase):
    def test_build_workflow_runs_maven_build_and_tests(self):
        workflow = WORKFLOWS / "build-test.yml"
        self.assertTrue(workflow.is_file(), "build/test workflow is missing")
        content = workflow.read_text()
        self.assertIn("actions/setup-java", content)
        self.assertIn("java-version: '17'", content)
        self.assertIn("clean install -Dpublic", content)

    def test_security_workflow_scans_dependencies_and_fails_on_findings(self):
        workflow = WORKFLOWS / "security-scan.yml"
        self.assertTrue(workflow.is_file(), "security workflow is missing")
        content = workflow.read_text()
        self.assertIn("aquasecurity/trivy-action", content)
        self.assertIn("scan-type: 'fs'", content)
        self.assertIn("skip-dirs: '**/target,**/node_modules,**/build'", content)
        self.assertIn("exit-code: '1'", content)
        self.assertIn("format: 'sarif'", content)
        self.assertIn("clean install -Dpublic -DskipTests", content)
        self.assertLess(
            content.index("clean install -Dpublic -DskipTests"),
            content.index("aquasecurity/trivy-action"),
        )

    def test_workflows_use_read_only_permissions_by_default(self):
        for workflow in ("build-test.yml", "security-scan.yml"):
            content = (WORKFLOWS / workflow).read_text()
            self.assertIn("permissions:", content, f"{workflow} has no permission boundary")
            self.assertIn("contents: read", content, f"{workflow} must read source only")

    def test_maven_uses_corepack_for_declared_yarn_workspace_version(self):
        pom = (ROOT / "pom.xml").read_text()
        package = (ROOT / "package.json").read_text()
        self.assertIn('"packageManager": "yarn@3.2.3"', package)
        self.assertIn("<goal>install-node-and-corepack</goal>", pom)
        self.assertIn("<goal>corepack</goal>", pom)
        self.assertNotIn("<yarn.version>v1.22.19</yarn.version>", pom)

    def test_yarn_uses_node_modules_linker_for_maven_corepack_execution(self):
        yarn_config = ROOT / ".yarnrc.yml"
        self.assertTrue(yarn_config.is_file(), "Yarn linker configuration is missing")
        self.assertIn("nodeLinker: node-modules", yarn_config.read_text())

    def test_yarn_generated_files_are_ignored(self):
        gitignore = (ROOT / ".gitignore").read_text()
        self.assertIn("node_modules/", gitignore)
        self.assertIn(".yarn/cache/", gitignore)
        self.assertIn(".yarn/install-state.gz", gitignore)
        self.assertIn("__pycache__/", gitignore)
        self.assertIn("groovy-classes/", gitignore)

    def test_all_frontend_maven_goals_use_corepack(self):
        poms = [ROOT / "pom.xml"]
        poms.extend((ROOT / "components").rglob("pom.xml"))
        poms.extend((ROOT / "plugins").rglob("pom.xml"))
        frontend_poms = [
            pom for pom in poms
            if "frontend-maven-plugin" in pom.read_text()
        ]
        self.assertTrue(frontend_poms)
        for pom in frontend_poms:
            content = pom.read_text()
            self.assertNotIn("<goal>yarn</goal>", content, str(pom.relative_to(ROOT)))
            self.assertNotIn("<goal>install-node-and-yarn</goal>", content, str(pom.relative_to(ROOT)))

    def test_rapture_css_name_matches_renamed_maven_artifact(self):
        pom = ROOT / "components" / "lingote-rapture" / "pom.xml"
        root_pom = (ROOT / "pom.xml").read_text()
        module_pom = pom.read_text()
        self.assertIn("${project.artifactId}-debug.css", root_pom)
        self.assertIn("<artifactId>lingote-rapture</artifactId>", module_pom)
        css = ROOT / "components/lingote-rapture/src/main/resources/static/rapture/resources/lingote-rapture-debug.css"
        self.assertTrue(css.is_file(), "renamed Rapture CSS input is missing")

    def test_coreui_css_names_match_renamed_maven_artifact(self):
        directory = ROOT / "plugins/lingote-coreui-plugin/src/main/resources/static/rapture/resources"
        for suffix in ("debug", "prod"):
            self.assertTrue(
                (directory / f"lingote-coreui-plugin-{suffix}.css").is_file(),
                f"renamed CoreUI {suffix} CSS input is missing",
            )

    def test_no_renamed_plugin_keeps_nexus_prefixed_css_sources(self):
        css_sources = []
        for module_root in (ROOT / "components", ROOT / "plugins"):
            for module in module_root.iterdir():
                source_root = module / "src/main/resources"
                if source_root.is_dir():
                    css_sources.extend(source_root.rglob("static/rapture/resources/nexus-*-debug.css"))
                    css_sources.extend(source_root.rglob("static/rapture/resources/nexus-*-prod.css"))
        self.assertEqual([], css_sources, "CSS source filenames must match Lingote artifactIds")


if __name__ == "__main__":
    unittest.main()
