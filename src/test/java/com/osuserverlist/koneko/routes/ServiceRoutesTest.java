package com.osuserverlist.koneko.routes;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.Map;

import org.junit.jupiter.api.Test;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.osuserverlist.koneko.api.ApiException;

class ServiceRoutesTest {

    private static Object state(ServiceRoutes.Question question) {
        return ServiceRoutes.ask("test", question).get("state");
    }

    @Test
    void aServerIsRunningRefusingOrDown() {
        Map<String, Object> stats = ServiceRoutes.ask("test", () -> new ObjectMapper().createObjectNode().put("threads", 4));
        assertEquals("running", stats.get("state"));
        assertEquals(4, stats.get("threads"));
        assertEquals("refused", state(() -> { throw new ApiException(401, "no"); }));
        assertEquals("down", state(() -> { throw new ApiException(502, "no"); }));
    }
}
