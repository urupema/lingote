"""Structural contract for renaming first-party Maven modules to Lingote."""

from pathlib import Path
import json
import re
import unittest
import xml.etree.ElementTree as ET


ROOT = Path(__file__).resolve().parents[1]
PROJECT_AREAS = ("buildsupport", "assemblies", "components", "plugins", "testsuite", "thirdparty-bundles")
NS = {"m": "http://maven.apache.org/POM/4.0.0"}


def project_poms():
    poms = [ROOT / "pom.xml"]
    for area in PROJECT_AREAS:
        for pom in (ROOT / area).rglob("pom.xml"):
            if "src" not in pom.relative_to(ROOT).parts:
                poms.append(pom)
    return sorted(set(poms))


def artifact_id(root):
    return root.findtext("m:artifactId", namespaces=NS)


def old_project_artifact_ids():
    old_ids = set()
    for pom in project_poms():
        name = artifact_id(ET.parse(pom).getroot())
        if name and name.startswith("lingote-"):
            old_ids.add("nexus-" + name[len("lingote-"):])
    return old_ids


class LingoteModuleLayoutTest(unittest.TestCase):
    def test_first_party_maven_artifacts_use_lingote_prefix(self):
        old_names = []
        for pom in project_poms():
            root = ET.parse(pom).getroot()
            module_artifact_id = artifact_id(root)
            if module_artifact_id and module_artifact_id.startswith("nexus-"):
                old_names.append(f"{pom.relative_to(ROOT)}: {module_artifact_id}")

        self.assertFalse(
            old_names,
            f"{len(old_names)} project artifactIds still use nexus-: {old_names[:8]}",
        )

    def test_internal_maven_references_use_renamed_artifact_ids(self):
        internal_artifact_ids = {
            artifact_id(ET.parse(pom).getroot())
            for pom in project_poms()
            if artifact_id(ET.parse(pom).getroot())
        }
        old_ids = {name for name in internal_artifact_ids if name.startswith("nexus-")}
        stale_references = []

        for pom in project_poms():
            root = ET.parse(pom).getroot()
            for node in root.findall(".//m:artifactId", NS):
                if node.text in old_ids:
                    stale_references.append(f"{pom.relative_to(ROOT)}: {node.text}")

        self.assertFalse(
            stale_references,
            f"{len(stale_references)} internal POM references still use old artifactIds: "
            f"{stale_references[:8]}",
        )

    def test_maven_module_paths_exist_and_use_lingote_prefix(self):
        stale_paths = []
        missing_paths = []
        for pom in project_poms():
            root = ET.parse(pom).getroot()
            for module in root.findall("m:modules/m:module", NS):
                module_path = (pom.parent / module.text).resolve()
                relative = module_path.relative_to(ROOT)
                if not module_path.is_dir():
                    missing_paths.append(str(relative))
                if any(part.startswith("nexus-") for part in relative.parts):
                    stale_paths.append(str(relative))

        self.assertFalse(missing_paths, f"Unresolved Maven module paths: {missing_paths}")
        self.assertFalse(
            stale_paths,
            f"{len(stale_paths)} module paths still contain nexus-: {stale_paths[:8]}",
        )

    def test_yarn_workspaces_and_lockfile_match_renamed_paths(self):
        package = json.loads((ROOT / "package.json").read_text())
        lockfile = (ROOT / "yarn.lock").read_text()
        missing_directories = [
            workspace for workspace in package["workspaces"]
            if not (ROOT / workspace).is_dir()
        ]
        missing_lock_entries = [
            workspace for workspace in package["workspaces"]
            if f"workspace:{workspace}" not in lockfile
        ]

        self.assertFalse(missing_directories, f"Missing Yarn workspace directories: {missing_directories}")
        self.assertFalse(missing_lock_entries, f"Missing Yarn lockfile paths: {missing_lock_entries}")

    def test_assembly_features_reference_renamed_modules(self):
        stale_references = []
        for feature in (ROOT / "assemblies").rglob("feature.xml"):
            if "target" in feature.relative_to(ROOT).parts:
                continue
            content = feature.read_text()
            stale_references.extend(re.findall(r"\$\{mvn:(nexus-[^}]+)\}", content))
            stale_references.extend(re.findall(r"<feature>\s*(nexus-[^<\s]+)", content))

        self.assertFalse(
            stale_references,
            f"Assembly features still reference old Maven modules: {stale_references}",
        )

    def test_test_distribution_helpers_use_renamed_artifact_ids(self):
        old_ids = old_project_artifact_ids()
        stale_references = []
        for source in (ROOT / "components/lingote-pax-exam").rglob("*.java"):
            for line in source.read_text().splitlines():
                if re.search(r"\b(getArtifactVersion|nexusDistribution|nexusFeature|nexusPlugin|mavenBundle)\s*\(", line):
                    stale_references.extend(name for name in old_ids if f'"{name}"' in line)

        self.assertFalse(
            stale_references,
            f"Test distribution helpers still reference old Maven artifactIds: {stale_references}",
        )

    def test_oss_bootstrap_uses_renamed_feature_ids(self):
        edition_type = (ROOT / "components/lingote-bootstrap/src/main/java/org/sonatype/nexus/bootstrap/osgi/NexusEditionType.java").read_text()
        configurer = (ROOT / "components/lingote-bootstrap/src/main/java/org/sonatype/nexus/bootstrap/osgi/NexusEditionPropertiesConfigurer.java").read_text()
        defaults = (ROOT / "assemblies/lingote-base-overlay/src/main/resources/overlay/etc/nexus-default.properties").read_text()

        self.assertIn('OSS("lingote-oss-edition")', edition_type)
        self.assertIn('"lingote-datastore-mybatis"', configurer)
        self.assertIn("nexus-edition=lingote-oss-edition", defaults)
        self.assertIn("lingote-core-feature", defaults)

    def test_nxrm_script_uses_renamed_module_ids(self):
        content = (ROOT / "nxrm.groovy").read_text()
        old_ids = old_project_artifact_ids()
        selectors = re.findall(r":(nexus-[A-Za-z0-9-]+)", content)
        assemblies = re.findall(r'run\("(nexus-[A-Za-z0-9-]+)-"\)', content)
        stale_references = sorted(name for name in selectors + assemblies if name in old_ids)

        self.assertFalse(
            stale_references,
            f"nxrm.groovy still references old first-party module ids: {stale_references}",
        )

    def test_osgi_fragment_hosts_match_renamed_bundle_ids(self):
        feature = (ROOT / "assemblies/lingote-base-feature/src/main/feature/feature.xml").read_text()
        poms = (
            ROOT / "components/lingote-repository-services/pom.xml",
            ROOT / "components/lingote-repository-view/pom.xml",
        )
        fragment_hosts = re.findall(r"Fragment-Host=([^&<]+)", feature)
        for pom in poms:
            root = ET.parse(pom).getroot()
            fragment_hosts.extend(
                node.text
                for node in root.findall(".//m:Fragment-Host", NS)
                if node.text
            )

        self.assertIn("org.sonatype.nexus.lingote-siesta", fragment_hosts)
        self.assertEqual(
            fragment_hosts.count("org.sonatype.nexus.siesta"),
            0,
            f"RESTEasy fragments still target the old siesta bundle: {fragment_hosts}",
        )
        self.assertEqual(
            fragment_hosts.count("org.sonatype.nexus.repository-content"),
            0,
            f"Repository fragments still target the old repository-content bundle: {fragment_hosts}",
        )
        self.assertEqual(
            fragment_hosts.count("org.sonatype.nexus.lingote-repository-content"),
            2,
            f"Repository fragments do not both target the renamed bundle: {fragment_hosts}",
        )


if __name__ == "__main__":
    unittest.main()
