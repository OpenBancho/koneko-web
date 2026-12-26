package com.osuserverlist.koneko.routes;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.Map;

import org.junit.jupiter.api.Test;

import com.fasterxml.jackson.databind.ObjectMapper;

class LazerRoutesTest {

    private static final String LATEST = "https://github.com/OpenBancho/jarsu/releases/latest/download/";

    @Test
    void onlyAStrictServerGetsTheClientWithTheAnticheat() throws Exception {
        assertEquals(LATEST + "win-x64-jarsu-anticheat.zip", clientFor("{\"client_mode\":\"strict\"}").get("url"));
        assertEquals(LATEST + "win-x64-jarsu.zip", clientFor("{\"client_mode\":\"nonstrict\"}").get("url"));
        // lazer.jar before it reported a mode
        assertEquals(LATEST + "win-x64-jarsu.zip", clientFor("{\"api_version\":2}").get("url"));
    }

    private static Map<String, Object> clientFor(String info) throws Exception {
        return LazerRoutes.clientFor(new ObjectMapper().readTree(info));
    }
}
