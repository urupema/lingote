"""Contracts for the repository's CI and security workflows."""

from pathlib import Path
from xml.etree import ElementTree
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
        self.assertRegex(content, r"version:\s*'v\d+\.\d+\.\d+'")
        self.assertIn("clean install -Dpublic -DskipTests", content)
        self.assertIn("trivy-config: 'trivy.yaml'", content)
        self.assertIn("offline: true", (ROOT / "trivy.yaml").read_text())
        self.assertIn("scan-type: 'fs'", content)
        self.assertIn("exit-code: '1'", content)
        self.assertIn("format: 'sarif'", content)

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

    def test_no_legacy_commons_lang_dependency_or_imports(self):
        import xml.etree.ElementTree as ET

        namespace = {"m": "http://maven.apache.org/POM/4.0.0"}
        legacy_dependencies = []
        for pom in ROOT.rglob("pom.xml"):
            tree = ET.parse(pom)
            for dependency in tree.findall(".//m:dependency", namespace):
                group_id = dependency.findtext("m:groupId", namespaces=namespace)
                artifact_id = dependency.findtext("m:artifactId", namespaces=namespace)
                if (group_id, artifact_id) == ("commons-lang", "commons-lang"):
                    legacy_dependencies.append(str(pom.relative_to(ROOT)))
        self.assertEqual([], legacy_dependencies, "commons-lang 2.x has no fixed release")

        legacy_imports = []
        roots = (ROOT / "buildsupport", ROOT / "components", ROOT / "plugins", ROOT / "testsuite")
        for module_root in roots:
            for source in module_root.rglob("*.java"):
                if "target" in source.parts:
                    continue
                if "org.apache.commons.lang." in source.read_text(errors="replace"):
                    legacy_imports.append(str(source.relative_to(ROOT)))
        self.assertEqual([], legacy_imports, "use commons-lang3 or commons-text packages")

    def test_managed_dependencies_updated_in_this_slice_meet_trivy_fixed_floors(self):
        import re

        floors = {
            "buildsupport/rest/pom.xml": [("jackson2.version", "2.22.3")],
            "buildsupport/security/pom.xml": [
                ("bouncycastle.version", "1.85"),
            ],
            "buildsupport/groovy/pom.xml": [("ant.version", "1.10.11")],
            "pom.xml": [("karaf.version", "4.3.10")],
        }
        artifact_floors = {
            "buildsupport/commons/pom.xml": [("commons-lang3", "3.18.0"), ("commons-fileupload", "1.6.0")],
            "buildsupport/other/pom.xml": [("guava", "33.7.2"), ("plexus-utils", "3.6.1"), ("rhino", "1.7.15.1"),
                                            ("velocity-engine-core", "2.4"), ("tika-core", "3.4.0")],
            "buildsupport/rest/pom.xml": [("jsoup", "1.23.2"), ("jakarta.mail", "1.6.8")],
            "buildsupport/testing/pom.xml": [("xmlunit-core", "2.10.0"), ("netty-all", "4.1.137")],
            "buildsupport/db/pom.xml": [("postgresql", "42.7.11"), ("mybatis", "3.5.20")],
            "components/lingote-security/pom.xml": [("commons-beanutils", "1.11.0")],
            "buildsupport/security/pom.xml": [("commons-beanutils", "1.11.0")],
        }

        def numbers(version):
            return tuple(int(part) for part in re.findall(r"\d+", version)[:4])

        def at_least(version, floor):
            return numbers(version) >= numbers(floor)

        low = []
        for pom, props in floors.items():
            text = (ROOT / pom).read_text()
            for name, floor in props:
                value = re.search(rf"<{re.escape(name)}>([^<]+)</", text).group(1)
                if not at_least(value, floor):
                    low.append(f"{pom}:{name}={value}<{floor}")
        for pom, artifacts in artifact_floors.items():
            text = (ROOT / pom).read_text()
            for artifact, floor in artifacts:
                value = re.search(
                    rf"<artifactId>{re.escape(artifact)}</artifactId>\s*<version>([^<]+)</", text
                ).group(1)
                if not at_least(value, floor):
                    low.append(f"{pom}:{artifact}={value}<{floor}")
        self.assertEqual([], low, "managed versions must include Trivy fixed releases")

    def test_frontend_toolchain_and_lockfile_meet_trivy_fixed_floors(self):
        import re

        pom = (ROOT / "pom.xml").read_text()
        node = re.search(r"<node.version>v(\d+)\.", pom).group(1)
        # tar 8 and minimatch 11 (the only fixed lines) need Node 22.
        self.assertGreaterEqual(int(node), 22, "declared Node must run fixed tar/minimatch")

        floors = {
            "axios": "1.20.0", "dompurify": "3.5.0", "tar": "8.0.2", "minimatch": "3.1.4",
            "js-yaml": "3.15.2", "micromatch": "4.0.8", "braces": "3.0.3",
            "decode-uri-component": "0.5.1", "tmp": "0.2.6", "uuid": "11.1.1", "prismjs": "1.30.0",
            "@babel/core": "7.29.6", "@babel/runtime": "7.26.10",
        }
        locked = re.findall(r'^"?(@?[^@\s"]+)@[^\n]*\n  version: ([^\n]+)', (ROOT / "yarn.lock").read_text(), re.M)

        def numbers(version):
            return tuple(int(part) for part in re.findall(r"\d+", version)[:3])

        low = sorted({f"{name}@{version}" for name, version in locked
                      if name in floors and numbers(version) < numbers(floors[name])})
        self.assertEqual([], low, "yarn.lock must resolve Trivy fixed releases")
        self.assertNotRegex((ROOT / "yarn.lock").read_text(), r'^"ip@', "ip has no fixed release")
        # minimatch 7.x/9.x/10.x lines have no fixed release; 3.x is fixed in 3.1.4.
        self.assertEqual([], [v for n, v in locked if n == "minimatch" and numbers(v)[0] in (7, 9, 10)])
        # glob 10.x-13.x CLI advisories are fixed only in 14+; 6.x/7.x are unaffected.
        self.assertEqual([], [v for n, v in locked if n == "glob" and 10 <= numbers(v)[0] < 14])

    def test_trivy_can_see_the_shiro_modules_embedded_in_the_bundle(self) -> None:
        """Trivy skips optional dependencies, so an optional one would never be reported again."""
        ns = {"m": "http://maven.apache.org/POM/4.0.0"}
        pom = ElementTree.parse(ROOT / "thirdparty-bundles/shiro/pom.xml")
        optional = {
            dependency.findtext("m:artifactId", namespaces=ns): dependency.findtext("m:optional", "false", ns)
            for dependency in pom.findall("m:dependencies/m:dependency", ns)
        }
        self.assertEqual("false", optional.get("shiro-web"))
        self.assertEqual("false", optional.get("shiro-guice"))


if __name__ == "__main__":
    unittest.main()
