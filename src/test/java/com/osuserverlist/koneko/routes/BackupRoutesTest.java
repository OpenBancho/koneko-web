package com.osuserverlist.koneko.routes;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;

class BackupRoutesTest {

    private static final ObjectMapper MAPPER = new ObjectMapper();

    private static ObjectNode settings() throws Exception {
        return (ObjectNode) MAPPER.readTree("""
                {"enabled":true,"here":true,"kind":"s3","endpoint":"https://abc.r2.cloudflarestorage.com","bucket":"my-backups",
                 "key":"id","secret":"","password":"","path":"openbancho","host":"","port":22,"user":"","url":"","login":"","region":"auto",
                 "every":24,"at":4,"dumps":14,"daily":14,"weekly":0,"monthly":3,"limit":0,"replays":true}""");
    }

    private static void refused(String name, Object value) throws Exception {
        ObjectNode sent = settings();
        sent.set(name, MAPPER.valueToTree(value));
        assertThrows(IllegalArgumentException.class, () -> BackupRoutes.checked(sent), name + " = " + value);
    }

    @Test
    void onlyKnownSettingsPass() throws Exception {
        ObjectNode checked = BackupRoutes.checked(settings().put("run", "rm -rf /"));
        assertEquals("my-backups", checked.path("bucket").asText());
        assertEquals(24, checked.path("every").asInt());
        assertFalse(checked.has("run"));
        assertTrue(checked.path("replays").asBoolean());
        assertFalse(checked.path("maps").asBoolean());
    }

    @Test
    void whatCannotBeRightIsRefused() throws Exception {
        refused("kind", "local");
        refused("kind", "");
        refused("endpoint", "");
        refused("endpoint", "file:///etc");
        refused("endpoint", "https://user:pass@example.com");
        refused("host", "-oProxyCommand=sh");
        refused("user", "-l");
        refused("path", "../other");
        refused("path", "a\nb");
        refused("password", "short");
        refused("every", 5);
        refused("at", 24);
        refused("daily", 0);
        refused("port", "22");
        ObjectNode sftp = settings().put("kind", "sftp");
        assertThrows(IllegalArgumentException.class, () -> BackupRoutes.checked(sftp));
        BackupRoutes.checked(sftp.put("host", "u1.your-storagebox.de").put("user", "u1").put("port", 23));
    }

    @Test
    void nothingIsNeededWhileItIsOff() throws Exception {
        assertFalse(BackupRoutes.checked(settings().put("enabled", false).put("endpoint", "")).path("enabled").asBoolean());
    }

    @Test
    void aSilentServiceIsNotRunning(@TempDir Path folder) throws Exception {
        assertFalse(BackupRoutes.status(folder, Instant.now()).path("running").asBoolean());
        Files.writeString(folder.resolve("status.json"), "{\"state\":\"idle\"}");
        assertTrue(BackupRoutes.status(folder, Instant.now()).path("running").asBoolean());
        assertFalse(BackupRoutes.status(folder, Instant.now().plusSeconds(600)).path("running").asBoolean());
    }

    @Test
    void aRequestIsLeftForTheServiceAlone(@TempDir Path folder) throws Exception {
        BackupRoutes.leave(folder, MAPPER.createObjectNode().put("action", "run"));
        assertEquals("run", MAPPER.readTree(folder.resolve("request.json").toFile()).path("action").asText());
        try (var files = Files.list(folder)) {
            assertEquals(1, files.count());
        }
    }
}
