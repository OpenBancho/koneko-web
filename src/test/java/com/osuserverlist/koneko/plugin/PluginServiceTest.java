package com.osuserverlist.koneko.plugin;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.osuserverlist.shared.plugin.PluginFolder;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.jar.Attributes;
import java.util.jar.JarEntry;
import java.util.jar.JarOutputStream;
import java.util.jar.Manifest;

import javax.tools.ToolProvider;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import com.osuserverlist.koneko.config.SiteConfig;

class PluginServiceTest {

    @TempDir
    Path temp;

    @Test
    void writeThenReadState() throws Exception {
        PluginFolder.State state = new PluginFolder.State(Set.of("b", "a"), Set.of("x-1.jar"));
        PluginState.write(temp, state);
        assertEquals(state, PluginFolder.readState(temp));
    }

    @Test
    void damagedStateReadsAsEmpty() throws Exception {
        Files.writeString(temp.resolve("state.json"), "{\"disabled\":[");
        assertEquals(PluginFolder.State.empty(), PluginFolder.readState(temp));
    }

    @Test
    void removedFilesAreDeletedAndUnlisted() throws Exception {
        Path outside = Files.writeString(temp.resolve("keep.jar"), "x");
        Path folder = Files.createDirectory(temp.resolve("plugins"));
        Files.writeString(folder.resolve("gone-1.jar"), "x");

        PluginFolder.State left = PluginState.deleteRemoved(folder,
                new PluginFolder.State(Set.of(), Set.of("gone-1.jar", "../keep.jar")));

        assertFalse(Files.exists(folder.resolve("gone-1.jar")));
        assertTrue(Files.exists(outside));
        assertTrue(left.removed().isEmpty());
        assertEquals(left, PluginFolder.readState(folder));
    }

    @Test
    void readsNoStatusFromAServerThatNeverStarted() {
        assertNull(PluginState.readStatus(temp, "lazer"));
    }

    /** One boot for all of it, because the host is static: a site has exactly one. */
    @Test
    void bootKeepsGoodPluginsAndDropsTheRest() throws Exception {
        String koneko = "public class Part implements com.osuserverlist.koneko.plugin.api.KonekoExtension {"
                + "public void register(com.osuserverlist.koneko.plugin.api.PluginRegistry r) { %s }}";
        String action = "com.osuserverlist.koneko.plugin.api.PluginAction.get(\"/x\", c -> {})";

        plugin("good", koneko.formatted("r.staffAction(" + action + ".asAbsolute());"));
        plugin("broken", koneko.formatted("r.action(" + action + "); r.hideNavItem(\"home\");"
                + "if (true) throw new IllegalStateException();"));
        plugin("off", koneko.formatted("r.action(" + action + ");"));
        PluginState.write(temp, new PluginFolder.State(Set.of("off"), Set.of()));

        PluginService.boot(temp, new SiteConfig());
        try {
            Contributions all = PluginService.contributions();
            assertEquals(List.of("good"), PluginService.pluginIds());
            assertEquals(1, all.actions.size());
            assertTrue(all.actions.get(0).staff());
            assertEquals("/plugins/good/x", all.actions.get(0).mountedPath());
            assertTrue(all.hiddenNav.isEmpty());

            Map<String, PluginFolder.Status> status = PluginState.readStatus(temp, "koneko");
            assertEquals("started", status.get("good").state());
            assertEquals("failed", status.get("broken").state());
            assertEquals("disabled", status.get("off").state());
        } finally {
            PluginService.shutdown();
        }
    }

    private void plugin(String id, String source) throws Exception {
        Path work = Files.createDirectories(temp.resolve("work-" + id));
        Path file = Files.writeString(work.resolve("Part.java"), "package demo;\n" + source);
        List<String> args = new ArrayList<>(List.of("-proc:none", "-cp", System.getProperty("java.class.path"),
                "-d", work.toString(), file.toString()));
        assertEquals(0, ToolProvider.getSystemJavaCompiler().run(null, null, null, args.toArray(String[]::new)));

        Manifest manifest = new Manifest();
        manifest.getMainAttributes().put(Attributes.Name.MANIFEST_VERSION, "1.0");
        manifest.getMainAttributes().putValue("Plugin-Id", id);
        manifest.getMainAttributes().putValue("Plugin-Version", "1.0.0");

        try (OutputStream out = Files.newOutputStream(temp.resolve(id + "-1.0.0.jar"));
                JarOutputStream jar = new JarOutputStream(out, manifest)) {
            jar.putNextEntry(new JarEntry("demo/Part.class"));
            jar.write(Files.readAllBytes(work.resolve("demo/Part.class")));
            jar.putNextEntry(new JarEntry("META-INF/extensions.idx"));
            jar.write("demo.Part".getBytes());
        }
    }
}
