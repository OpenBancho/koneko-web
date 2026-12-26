package com.osuserverlist.koneko.theme;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * The refusals {@link ThemeSecurity} exists for.
 *
 * <p>These are written as the attacks they are meant to stop rather than as method coverage,
 * because the thing worth knowing about this class is not that its branches execute - it is
 * that a stylesheet cannot phone home.
 *
 * <h2>Why some cases assert on the message</h2>
 *
 * <p>Several inputs would be refused by more than one rule. A test that only asserts "something
 * was thrown" passes even when the rule it was written for is gone, so where that applies the
 * assertion names the rule that has to do the refusing.
 */
@DisplayName("ThemeSecurity")
class ThemeSecurityTest {

    @Nested
    @DisplayName("CSS admission")
    class CssAdmission {

        @Test
        @DisplayName("allows plain styling")
        void allowsPlainCss() {
            String css = ".a{color:#fff;font-size:14px}";

            assertEquals(css, ThemeSecurity.requireSafeCss(css));
        }

        @Test
        @DisplayName("allows an image the theme carries itself")
        void allowsDataUriImage() {
            // A theme that cannot carry its own background is not much of a theme, and a
            // data: URI reaches nobody.
            ThemeSecurity.requireSafeCss(".a{background:url(data:image/png;base64,AAA)}");
            ThemeSecurity.requireSafeCss(".a{background:url(blob:abc)}");
        }

        @Test
        @DisplayName("treats null and blank CSS as empty rather than failing")
        void treatsMissingCssAsEmpty() {
            // A theme with no CSS is normal input, not an error.
            assertEquals("", ThemeSecurity.requireSafeCss(null));
            assertEquals("", ThemeSecurity.requireSafeCss("   "));
        }

        @ParameterizedTest(name = "refuses [{0}]")
        @DisplayName("refuses a second stylesheet arriving after the approved one")
        @ValueSource(strings = {
            "@import url('//evil.example.net/x.css');",
            "@IMPORT url('//evil.example.net/x.css');",
            "@namespace svg url(http://www.w3.org/2000/svg);",
            "@document url-prefix() { .a { color: red } }"
        })
        void refusesForbiddenAtRules(String css) {
            // The approval names a payload. An @import is an unreviewed second payload, and it
            // carries the visitor's IP to whoever serves it.
            assertThrows(IllegalArgumentException.class, () -> ThemeSecurity.requireSafeCss(css));
        }

        @ParameterizedTest(name = "refuses [{0}]")
        @DisplayName("refuses a stylesheet that reaches the network")
        @ValueSource(strings = {
            "input[value^=a]{background:url(//evil.example.net/a)}",
            ".a{background:url(https://evil.example.net/a)}",
            ".a{background:url(http://evil.example.net/a)}",
            ".a{background:url( '//evil.example.net/a' )}",
            ".a{background:URL(\"//evil.example.net/a\")}"
        })
        void refusesRemoteUrls(String css) {
            // The first case is the one that matters: an attribute selector plus a remote
            // url() is a keylogger built out of stylesheet, one request per character typed.
            IllegalArgumentException e = assertThrows(IllegalArgumentException.class,
                    () -> ThemeSecurity.requireSafeCss(css));

            assertTrue(e.getMessage().contains("remote"), e.getMessage());
        }

        @ParameterizedTest(name = "refuses [{0}]")
        @DisplayName("refuses script execution from a stylesheet")
        @ValueSource(strings = {
            ".a{width:expression(alert(1))}",
            ".a{-moz-binding:url(x.xml)}",
            ".a{behavior:url(x.htc)}",
            ".a{behaviour:url(x.htc)}"
        })
        void refusesScriptConstructs(String css) {
            assertThrows(IllegalArgumentException.class, () -> ThemeSecurity.requireSafeCss(css));
        }

        @Test
        @DisplayName("refuses CSS larger than the cap")
        void refusesOversizedCss() {
            // The cap is 200 KB; a megabyte of CSS is a denial of service, not a colour scheme.
            String huge = ".a{color:#fff}".repeat(20_000);

            IllegalArgumentException e = assertThrows(IllegalArgumentException.class,
                    () -> ThemeSecurity.requireSafeCss(huge));

            assertTrue(e.getMessage().contains("200 KB"), e.getMessage());
        }
    }

    @Nested
    @DisplayName("custom property names")
    class VariableNames {

        @ParameterizedTest(name = "allows {0}")
        @ValueSource(strings = { "--accent", "--accent-hover", "--c1", "--A-b-2" })
        void allowsCustomProperties(String name) {
            assertTrue(ThemeSecurity.isSafeVariableName(name));
        }

        @ParameterizedTest(name = "refuses {0}")
        @ValueSource(strings = {
            "color",                    // not a custom property: would set a real one
            "-accent",                  // single dash
            "--a:b;c",                  // closes the declaration and starts another
            "--a}html{display:none",    // closes the rule entirely
            "--a b",                    // whitespace
            "--"                        // no name at all
        })
        void refusesEverythingElse(String name) {
            assertFalse(ThemeSecurity.isSafeVariableName(name));
        }

        @Test
        @DisplayName("refuses null")
        void refusesNull() {
            assertFalse(ThemeSecurity.isSafeVariableName(null));
        }

        @Test
        @DisplayName("refuses a name longer than the cap")
        void refusesOverlongName() {
            assertFalse(ThemeSecurity.isSafeVariableName("--" + "a".repeat(80)));
        }
    }

    @Nested
    @DisplayName("custom property values")
    class VariableValues {

        @ParameterizedTest(name = "allows {0}")
        @ValueSource(strings = {
            "#ff4d8d",
            "rgb(255, 77, 141)",
            "rgba(255, 77, 141, 0.5)",
            "hsl(340, 100%, 50%)",
            "calc(100% - 4px)",
            "var(--accent)",
            "clamp(1rem, 2vw, 3rem)",
            "linear-gradient(#fff, #000)",
            "2px",
            "bold"
        })
        void allowsColourSchemeVocabulary(String value) {
            assertTrue(ThemeSecurity.isSafeVariableValue(value), value);
        }

        @ParameterizedTest(name = "refuses {0}")
        @ValueSource(strings = {
            "url(//evil.example.net/a)",            // reaches the network
            "red; background:url(//evil/a)",        // escapes its own declaration
            "expression(alert(1))",                 // executes
            "attr(href)",                           // reads the document
            "image-set('//evil/a' 1x)",             // reaches the network
            "\"quoted\"",                           // quotes are not in the vocabulary
            "a:b"                                   // colon: starts another declaration
        })
        void refusesEverythingElse(String value) {
            assertFalse(ThemeSecurity.isSafeVariableValue(value), value);
        }

        @Test
        @DisplayName("refuses a disallowed function hidden among allowed ones")
        void refusesDisallowedFunctionAmongAllowed() {
            // Every call in the value is checked, not just the first: finding rgb() at the
            // front must not vouch for what follows it.
            assertFalse(ThemeSecurity.isSafeVariableValue("rgb(1,2,3) url(//evil/a)"));
            assertFalse(ThemeSecurity.isSafeVariableValue("calc(1px) attr(href)"));
        }

        @Test
        @DisplayName("refuses a function name spelled in a different case")
        void refusesRegardlessOfCase() {
            // The allowlist is case insensitive, so URL( must be refused exactly like url(.
            assertFalse(ThemeSecurity.isSafeVariableValue("URL(//evil/a)"));
            assertFalse(ThemeSecurity.isSafeVariableValue("Url(//evil/a)"));
        }

        @ParameterizedTest(name = "refuses blank [{0}]")
        @ValueSource(strings = { "", "   " })
        void refusesBlank(String value) {
            assertFalse(ThemeSecurity.isSafeVariableValue(value));
        }

        @Test
        @DisplayName("refuses null")
        void refusesNull() {
            assertFalse(ThemeSecurity.isSafeVariableValue(null));
        }

        @Test
        @DisplayName("refuses a value longer than the cap")
        void refusesOverlongValue() {
            assertFalse(ThemeSecurity.isSafeVariableValue("#fff " + "a".repeat(200)));
        }
    }

    @Nested
    @DisplayName("fingerprint")
    class Fingerprint {

        @Test
        @DisplayName("is stable for the same payload")
        void isStable() {
            String json = "{\"id\":\"x\",\"custom_js\":\"a\"}";

            assertEquals(ThemeSecurity.fingerprint(json), ThemeSecurity.fingerprint(json));
        }

        @Test
        @DisplayName("changes when the script changes")
        void changesWithTheScript() {
            // The property the whole consent model rests on: a source that swaps its code
            // loses the approval it was given, so the theme deactivates itself instead of
            // shipping something nobody looked at.
            assertNotEquals(
                    ThemeSecurity.fingerprint("{\"id\":\"x\",\"custom_js\":\"a\"}"),
                    ThemeSecurity.fingerprint("{\"id\":\"x\",\"custom_js\":\"b\"}"));
        }

        @Test
        @DisplayName("changes on a one character edit")
        void changesOnASingleCharacter() {
            assertNotEquals(
                    ThemeSecurity.fingerprint("{\"a\":1}"),
                    ThemeSecurity.fingerprint("{\"a\":2}"));
        }

        @Test
        @DisplayName("is 64 lowercase hex characters")
        void isHexOfExpectedLength() {
            // Stored in a config file and compared as a string, so the encoding is part of the
            // contract rather than an implementation detail.
            String hash = ThemeSecurity.fingerprint("{}");

            assertEquals(64, hash.length());
            assertTrue(hash.matches("^[0-9a-f]{64}$"), hash);
        }

        @Test
        @DisplayName("matches the known SHA-256 of the empty string")
        void matchesKnownSha256() {
            // Pinned against a value computed outside this codebase, so this would catch the
            // algorithm being swapped as well as the hex encoding being wrong.
            assertEquals("e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855",
                    ThemeSecurity.fingerprint(""));
        }

        @Test
        @DisplayName("matches the UTF-8 SHA-256 of non-ASCII text")
        void hashesNonAsciiAsUtf8() {
            // The expected value is the UTF-8 digest of "héllo". The ISO-8859-1 digest is
            // c63c19ed..., so an encoding change of that kind would show up here.
            //
            // Worth knowing what this does not prove: since JEP 400 the default charset is
            // UTF-8 on every JDK this project supports, so dropping the explicit
            // StandardCharsets.UTF_8 in the source would not fail this test. The explicit
            // charset is still correct - it is what stops the digest depending on the JVM's
            // locale on an older or reconfigured runtime - but it is documentation of intent
            // that the platform now happens to agree with, not something a test can pin here.
            assertEquals("3c48591d8d098a4538f5e013dfcf406e948eac4d3277b10bf614e295d6068179",
                    ThemeSecurity.fingerprint("héllo"));
        }
    }
}
