package com.ohtoson.secretguard.core;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.NodeList;

import javax.xml.parsers.DocumentBuilderFactory;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.*;

/** Validates META-INF/plugin.xml structure, descriptor fields and project docs. */
class PluginDescriptorTest {
    private static Document doc;

    @BeforeAll
    static void load() throws Exception {
        try (InputStream in = PluginDescriptorTest.class.getResourceAsStream("/META-INF/plugin.xml")) {
            assertNotNull(in, "META-INF/plugin.xml must be on the classpath");
            DocumentBuilderFactory f = DocumentBuilderFactory.newInstance();
            f.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
            doc = f.newDocumentBuilder().parse(in);
        }
    }

    private static String text(String tag) {
        NodeList nl = doc.getElementsByTagName(tag);
        assertTrue(nl.getLength() > 0, "missing <" + tag + ">");
        return nl.item(0).getTextContent().trim();
    }

    private static List<Element> elements(String tag) {
        NodeList nl = doc.getElementsByTagName(tag);
        List<Element> out = new ArrayList<>();
        for (int i = 0; i < nl.getLength(); i++) out.add((Element) nl.item(i));
        return out;
    }

    @Test
    void identityFields() {
        assertEquals("com.ohtoson.secretguard", text("id"));
        String name = text("name");
        assertTrue(name.contains("SecretGuard"));
        assertTrue(name.contains("Secret Leak Blocker"));
        assertFalse(name.contains("\u2014"), "Marketplace name rules disallow em dashes - use ASCII '-'");
        Element vendor = elements("vendor").get(0);
        assertEquals("Ohtoson", vendor.getTextContent().trim());
        assertTrue(vendor.getAttribute("url").contains("github.com/gaiceson/secretguard-jetbrains"));
    }

    @Test
    void descriptionAndChangeNotesAreSubstantial() {
        String description = text("description");
        assertTrue(description.length() > 500, "description too short: " + description.length());
        assertTrue(description.contains("Free"));
        assertTrue(description.contains("Pro"));
        assertTrue(description.contains("$19"));
        assertTrue(description.contains("[REDACTED]"));
        assertTrue(description.contains("process.env."));
        assertTrue(description.contains(".secretguardignore"));
        assertTrue(description.contains("pre-commit"));
        assertTrue(description.contains(".env.example"));
        assertTrue(description.contains("48 built-in patterns"));
        assertTrue(description.contains("https://gaiceson.gumroad.com/l/secretguard-pro"));
        assertTrue(description.contains("api.gumroad.com"));
        assertTrue(description.contains("No telemetry"));
        assertTrue(description.contains("MIT"));
        assertFalse(description.toLowerCase().contains("openai api key prefix"));
        String notes = text("change-notes");
        assertTrue(notes.length() > 100);
        assertTrue(notes.contains("1.0.0"));
    }

    @Test
    void compatibility() {
        Element ideaVersion = elements("idea-version").get(0);
        assertEquals("241", ideaVersion.getAttribute("since-build"));
        assertEquals("", ideaVersion.getAttribute("until-build"), "until-build should be open-ended (unset)");
        List<String> deps = new ArrayList<>();
        for (Element d : elements("depends")) deps.add(d.getTextContent().trim());
        assertTrue(deps.contains("com.intellij.modules.platform"));
    }

    @Test
    void extensionsRegistered() {
        List<Element> notifications = elements("notificationGroup");
        assertEquals(1, notifications.size());
        assertEquals("SecretGuard", notifications.get(0).getAttribute("id"));

        Set<String> services = new HashSet<>();
        for (Element s : elements("applicationService")) services.add(s.getAttribute("serviceImplementation"));
        assertEquals(Set.of("com.ohtoson.secretguard.SecretGuardSettingsService",
                "com.ohtoson.secretguard.SecretGuardLicenseService"), services);

        List<Element> configs = elements("applicationConfigurable");
        assertEquals(1, configs.size());
        assertEquals("com.ohtoson.secretguard.SecretGuardConfigurable", configs.get(0).getAttribute("instance"));
        assertEquals("SecretGuard", configs.get(0).getAttribute("displayName"));

        List<Element> inspections = elements("localInspection");
        assertEquals(1, inspections.size());
        Element insp = inspections.get(0);
        assertEquals("SecretGuardSecrets", insp.getAttribute("shortName"));
        assertEquals("com.ohtoson.secretguard.SecretGuardInspection", insp.getAttribute("implementationClass"));
        assertEquals("true", insp.getAttribute("enabledByDefault"));
        assertEquals("SecretGuard", insp.getAttribute("groupName"));
    }

    @Test
    void allActionsAreRegisteredAndGrouped() {
        Set<String> actionIds = new HashSet<>();
        for (Element a : elements("action")) {
            String id = a.getAttribute("id");
            actionIds.add(id);
            assertFalse(a.getAttribute("class").isEmpty(), "missing class for " + id);
        }
        Set<String> expected = Set.of(
                "SecretGuard.ScanCurrentFile", "SecretGuard.ScanOpenTabs", "SecretGuard.FixAllInFile",
                "SecretGuard.ShowMenu", "SecretGuard.ScanWorkspace", "SecretGuard.ScanStaged",
                "SecretGuard.InstallGitHook", "SecretGuard.RemoveGitHook", "SecretGuard.EditIgnoreFile",
                "SecretGuard.ManageCustomRules", "SecretGuard.ExportReport", "SecretGuard.GenerateEnvExample",
                "SecretGuard.ActivateLicense", "SecretGuard.VerifyLicense", "SecretGuard.DeactivateLicense",
                "SecretGuard.Upgrade", "SecretGuard.LicenseStatus", "SecretGuard.OpenSettings");
        assertEquals(expected, actionIds);

        List<String> groupRefs = new ArrayList<>();
        List<String> groupTargets = new ArrayList<>();
        for (Element g : elements("group")) {
            if ("SecretGuard.ToolsGroup".equals(g.getAttribute("id"))) {
                assertEquals("SecretGuard", g.getAttribute("text"));
                for (Element ref : elementsIn(g, "reference")) groupRefs.add(ref.getAttribute("ref"));
                for (Element add : elementsIn(g, "add-to-group")) groupTargets.add(add.getAttribute("group-id"));
            }
        }
        assertTrue(groupTargets.contains("ToolsMenu"));
        assertEquals(18, groupRefs.size());
        assertEquals(expected, new HashSet<>(groupRefs));
    }

    private static List<Element> elementsIn(Element parent, String tag) {
        NodeList nl = parent.getElementsByTagName(tag);
        List<Element> out = new ArrayList<>();
        for (int i = 0; i < nl.getLength(); i++) out.add((Element) nl.item(i));
        return out;
    }

    @Test
    void menuPlacementsAndShortcuts() {
        Set<String> editorPopup = new HashSet<>();
        Set<String> projectPopup = new HashSet<>();
        for (Element a : elements("action")) {
            String id = a.getAttribute("id");
            for (Element add : elementsIn(a, "add-to-group")) {
                String g = add.getAttribute("group-id");
                if ("EditorPopupMenu".equals(g)) editorPopup.add(id);
                if ("ProjectViewPopupMenu".equals(g)) projectPopup.add(id);
            }
        }
        assertTrue(editorPopup.contains("SecretGuard.ScanCurrentFile"));
        assertTrue(editorPopup.contains("SecretGuard.FixAllInFile"));
        assertTrue(projectPopup.contains("SecretGuard.ScanWorkspace"));
    }

    @Test
    void pluginIconExists() throws Exception {
        try (InputStream in = PluginDescriptorTest.class.getResourceAsStream("/META-INF/pluginIcon.svg")) {
            assertNotNull(in, "pluginIcon.svg must be in META-INF");
            String svg = new String(in.readAllBytes(), StandardCharsets.UTF_8);
            assertTrue(svg.contains("width=\"40\""));
            assertTrue(svg.contains("height=\"40\""));
            assertTrue(svg.contains("viewBox=\"0 0 40 40\""));
        }
    }

    @Test
    void projectDocsAndLicense() throws Exception {
        Path root = Path.of("").toAbsolutePath();
        Path license = root.resolve("LICENSE");
        assertTrue(Files.exists(license), "LICENSE missing");
        String licenseText = Files.readString(license);
        assertTrue(licenseText.contains("MIT License"));
        assertTrue(licenseText.contains("Permission is hereby granted"));

        Path readme = root.resolve("README.md");
        assertTrue(Files.exists(readme), "README.md missing");
        String r = Files.readString(readme);
        assertTrue(r.contains("Free"));
        assertTrue(r.contains("Pro"));
        assertTrue(r.contains("$19"));
        assertTrue(r.contains("api.gumroad.com"));
        assertTrue(r.toLowerCase().contains("no telemetry"));
        assertTrue(r.contains("MIT"));
        assertTrue(r.contains("[REDACTED]"));
        assertTrue(r.contains("process.env."));
        assertTrue(r.contains(".secretguardignore"));
        assertTrue(r.contains("pre-commit"));
        assertTrue(r.contains(".env.example"));
        assertTrue(r.contains("https://gaiceson.gumroad.com/l/secretguard-pro"));
        for (String prefix : new String[]{"sk-", "ghp_", "gho_", "AKIA", "AIza", "xoxb-", "github_pat_", "sk_live_"}) {
            assertFalse(r.contains(prefix), "README should not contain literal token prefix: " + prefix);
        }
        assertTrue(Files.exists(root.resolve("CHANGELOG.md")));
    }

    @Test
    void sourceCodeOnlyReferencesAllowedNetworkEndpoints() throws Exception {
        List<String> allowed = List.of("api.gumroad.com", "gaiceson.gumroad.com", "github.com/gaiceson");
        Path src = Path.of("src/main/java");
        assertTrue(Files.isDirectory(src));
        List<Path> files = new ArrayList<>();
        try (var stream = Files.walk(src)) {
            stream.filter(p -> p.toString().endsWith(".java")).forEach(files::add);
        }
        assertTrue(files.size() > 10);
        Pattern url = Pattern.compile("https?://[A-Za-z0-9._~:/?#\\[\\]@!$&'()*+,;=%-]+");
        int urls = 0;
        for (Path file : files) {
            String text = Files.readString(file, StandardCharsets.UTF_8);
            Matcher m = url.matcher(text);
            while (m.find()) {
                urls++;
                String u = m.group();
                assertTrue(allowed.stream().anyMatch(u::contains), "Unexpected URL in " + file + ": " + u);
            }
            String withoutNoTelemetry = text.replaceAll("(?i)no telemetry", "");
            assertFalse(Pattern.compile("(?i)telemetry|analytics\\.|posthog|mixpanel|sentry").matcher(withoutNoTelemetry).find(),
                    "Unexpected telemetry reference in " + file);
        }
        assertTrue(urls > 0);
    }
}
