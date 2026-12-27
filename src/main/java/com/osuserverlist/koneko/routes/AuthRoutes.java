package com.osuserverlist.koneko.routes;

import java.security.SecureRandom;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.osuserverlist.koneko.App;
import com.osuserverlist.koneko.api.ApiException;
import com.osuserverlist.koneko.api.BanchoApi;
import com.osuserverlist.koneko.api.TokenPair;
import com.osuserverlist.koneko.auth.Auth;
import com.osuserverlist.koneko.auth.UserSession;
import com.osuserverlist.koneko.config.CaptchaProvider;
import com.osuserverlist.koneko.config.Env;
import com.osuserverlist.koneko.plugin.PluginService;
import com.osuserverlist.koneko.plugin.api.Events;
import com.osuserverlist.koneko.plugin.api.PluginUser;

import io.javalin.config.JavalinConfig;
import io.javalin.http.Context;

/**
 * Login and logout.
 *
 * <p>These routes are the only place where a password is handled, and it is
 * never stored: it goes straight into the password grant of the bancho.jar API
 * and is forgotten once the token pair comes back.
 *
 * <p>Registration works the same way. The API creates the account and answers
 * with a token pair right away, so the new player is logged in without the
 * password being sent a second time.
 */
public final class AuthRoutes {

    private static final Logger logger = LoggerFactory.getLogger("AuthRoutes");

    private static final ObjectMapper MAPPER = new ObjectMapper();
    private static final SecureRandom RANDOM = new SecureRandom();
    static final long PENDING_TTL_MS = 5L * 60_000L;

    record PendingLogin(int userId, String username, int privileges, TokenPair tokens, long expiresAtMs) {
    }

    private static final Map<String, PendingLogin> PENDING_LOGINS = new ConcurrentHashMap<>();

    private AuthRoutes() {
    }

    public static void register(JavalinConfig config) {
        config.routes.post("/auth/login", AuthRoutes::login);
        config.routes.post("/auth/login/verify", AuthRoutes::loginVerify);
        config.routes.get("/auth/forgot-password", AuthRoutes::sendsPasswordMails);
        config.routes.post("/auth/forgot-password", AuthRoutes::forgotPassword);
        config.routes.post("/auth/register", AuthRoutes::register);
        config.routes.post("/auth/logout", AuthRoutes::logout);
    }

    static String createPendingLogin(int userId, String username, int privileges, TokenPair tokens) {
        prunePending(System.currentTimeMillis());
        byte[] bytes = new byte[32];
        RANDOM.nextBytes(bytes);
        String challenge = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
        PENDING_LOGINS.put(challenge, new PendingLogin(userId, username, privileges, tokens,
                System.currentTimeMillis() + PENDING_TTL_MS));
        return challenge;
    }

    static PendingLogin getPendingLogin(String challenge) {
        if (challenge == null || challenge.isBlank()) {
            return null;
        }
        long now = System.currentTimeMillis();
        prunePending(now);
        PendingLogin pending = PENDING_LOGINS.get(challenge);
        if (pending == null || pending.expiresAtMs() <= now) {
            return null;
        }
        return pending;
    }

    static PendingLogin consumePendingLogin(String challenge, PendingLogin expected) {
        return PENDING_LOGINS.remove(challenge, expected) ? expected : null;
    }

    private static void prunePending(long now) {
        PENDING_LOGINS.entrySet().removeIf(entry -> {
            if (entry.getValue().expiresAtMs() <= now) {
                if (App.api != null && entry.getValue().tokens() != null) {
                    App.api.revokeRefreshToken(entry.getValue().tokens().getRefreshToken());
                }
                return true;
            }
            return false;
        });
    }

    private static void login(Context ctx) {
        String username = field(ctx, "username");
        String password = field(ctx, "password");

        if (username == null || username.isBlank() || password == null || password.isEmpty()) {
            ctx.status(400).json(Map.of("status", "Both a username and a password are required."));
            return;
        }

        // A second login in the same browser replaces the first one instead of
        // leaving an orphaned session with live tokens behind.
        if (Auth.current(ctx) != null) {
            Auth.destroy(ctx);
        }

        try {
            TokenPair tokens = App.api.passwordGrant(username.trim(), password, Env.DEFAULT_API_SCOPES);
            JsonNode info = App.api.userInfo(tokens.getAccessToken());
            JsonNode user = info.path("user");
            int userId = user.path("id").asInt();
            String name = user.path("name").asText(username.trim());
            int priv = user.path("priv").asInt();

            // Verified accounts may have TOTP enabled; hold tokens server-side until /auth/login/verify passes.
            if (user.path("verified").asBoolean(true) && twoFactorEnabled(tokens.getAccessToken())) {
                String challenge = createPendingLogin(userId, name, priv, tokens);
                ctx.header("Cache-Control", "no-store");
                ctx.json(Map.of("status", "two_factor_required", "challenge", challenge));
                return;
            }

            finishLogin(ctx, userId, name, priv, tokens);
        } catch (ApiException e) {
            // 401 from the grant means bad credentials; anything else is our
            // problem, not the player's, so it is worth a log line.
            if (e.getStatus() != 401) {
                logger.warn("Login of <{}> failed with {}: {}", username, e.getStatus(), e.getMessage());
            }

            int status = e.getStatus() == 401 ? 401 : e.getStatus();
            ctx.status(status).json(Map.of("status", e.getMessage()));
        }
    }

    private static boolean twoFactorEnabled(String accessToken) throws ApiException {
        try {
            return App.api.getAuthed("/api/v1/me/2fa", Map.of(), accessToken).path("enabled").asBoolean(false);
        } catch (ApiException e) {
            // Unverified accounts receive 403 from /api/v1/me/2fa and are gated on /verify anyway.
            if (e.getStatus() == 403) {
                return false;
            }
            throw e;
        }
    }

    /** An authenticator code (6 digits) or a backup code (8 letters and digits), or null when it is neither. */
    static String loginCode(String raw) {
        String code = raw == null ? "" : raw.replaceAll("[\\s-]", "").toUpperCase(Locale.ROOT);
        return code.matches("[0-9]{6}|[A-Z0-9]{8}") ? code : null;
    }

    private static void loginVerify(Context ctx) {
        String challenge = field(ctx, "challenge");
        String code = loginCode(field(ctx, "code"));

        if (code == null) {
            ctx.status(400).json(Map.of("status", "Enter the 6 digits from your app, or one of your 8-character backup codes."));
            return;
        }

        PendingLogin pending = getPendingLogin(challenge);
        if (pending == null) {
            ctx.status(401).json(Map.of("status", "This verification challenge has expired. Please log in again."));
            return;
        }

        try {
            // Letters and digits only, so nothing can escape JSON quotes.
            App.api.request("POST", "/api/v1/me/2fa", null, "{\"action\":\"verify\",\"code\":\"" + code + "\"}",
                    "application/json", pending.tokens().getAccessToken());
        } catch (ApiException e) {
            ctx.status(e.getStatus() < 400 ? 502 : e.getStatus()).json(Map.of("status", e.getMessage()));
            return;
        }

        if (consumePendingLogin(challenge, pending) == null) {
            ctx.status(401).json(Map.of("status", "This verification challenge has already been used."));
            return;
        }

        finishLogin(ctx, pending.userId(), pending.username(), pending.privileges(), pending.tokens());
    }

    private static void finishLogin(Context ctx, int userId, String username, int priv, TokenPair tokens) {
        UserSession session = Auth.establish(ctx, userId, username, priv, tokens);

        // Plugins see the login with the token, so one can call an
        // authenticated backend endpoint on the player's behalf right away.
        PluginService.events().publish(new Events.Login(ctx,
                new PluginUser(session.getUserId(), session.getUsername(),
                        session.getPrivileges(), tokens.getAccessToken())));

        Map<String, Object> body = new LinkedHashMap<>();
        body.put("status", "success");
        body.put("user", Map.of(
                "id", session.getUserId(),
                "name", session.getUsername(),
                "priv", session.getPrivileges()));

        ctx.json(body);
    }

    /**
     * Registration. Creates the account through the API and logs the browser in
     * with the token pair that comes back, so a new player lands on their own
     * profile instead of on the login form.
     *
     * <p>The captcha token is only carried through to bancho.jar,
     * which holds the secret key and does the verifying. Doing it here would be
     * pointless: the registration endpoint is public, so the check has to sit
     * with the endpoint that writes the row.
     */
    private static void register(Context ctx) {
        if (!App.site.getServer().isRegistration()) {
            ctx.status(403).json(Map.of("status", "Registration is currently closed."));
            return;
        }

        String username = field(ctx, "username");
        String email = field(ctx, "email");
        String password = field(ctx, "password");
        String confirmation = field(ctx, "password_confirmation");
        String captchaField = App.env.getCaptchaField();
        String captcha = captchaField.isEmpty() ? null : field(ctx, captchaField);

        if (captcha == null || captcha.isBlank()) {
            captcha = field(ctx, CaptchaProvider.TURNSTILE.getField());
        }

        if (captcha == null || captcha.isBlank()) {
            captcha = field(ctx, CaptchaProvider.RECAPTCHA.getField());
        }

        if (username == null || username.isBlank()
                || email == null || email.isBlank()
                || password == null || password.isEmpty()) {

            ctx.status(400).json(Map.of("status", "A username, an email address and a password are required."));
            return;
        }

        // Only checked here: the second field exists to catch a typo, so the API
        // has no reason to know about it.
        if (confirmation != null && !password.equals(confirmation)) {
            ctx.status(400).json(Map.of("status", "The two passwords do not match."));
            return;
        }

        // Registering while logged in as somebody else would leave that session
        // holding live tokens for an account the browser no longer shows.
        if (Auth.current(ctx) != null) {
            Auth.destroy(ctx);
        }

        try {
            BanchoApi.Registration created = App.api.registerAccount(username.trim(), email.trim(),
                    password, captcha, captchaField, Env.DEFAULT_API_SCOPES);

            Map<String, Object> body = new LinkedHashMap<>();
            body.put("status", "success");

            if (created.tokens() == null) {
                // The account exists but no token was issued. Say so plainly and
                // send them to the login form rather than pretending to be logged in.
                body.put("status", "created");
                body.put("message", "Your account was created, but you could not be logged in automatically. "
                        + "Please log in.");
                body.put("user", Map.of("id", created.id(), "name", created.name()));

                ctx.json(body);
                return;
            }

            UserSession session = Auth.establish(ctx, created.id(), created.name(),
                    created.privileges(), created.tokens());

            PluginService.events().publish(new Events.Login(ctx,
                    new PluginUser(session.getUserId(), session.getUsername(),
                            session.getPrivileges(), created.tokens().getAccessToken())));

            logger.info("Registered <{}>({}) from the website", session.getUsername(), session.getUserId());

            body.put("user", Map.of(
                    "id", session.getUserId(),
                    "name", session.getUsername(),
                    "priv", session.getPrivileges()));

            ctx.json(body);
        } catch (ApiException e) {
            // 400 is the visitor's own doing (a taken name, a weak password, an
            // unsolved captcha) and is simply shown to them; the rest is ours.
            if (e.getStatus() != 400) {
                logger.warn("Registration of <{}> failed with {}: {}", username, e.getStatus(), e.getMessage());
            }

            ctx.status(e.getStatus() == 0 ? 502 : e.getStatus()).json(Map.of("status", e.getMessage()));
        }
    }

    static String normalizeEmail(String raw) {
        if (raw == null) {
            return null;
        }
        String email = raw.trim();
        if (email.isEmpty() || email.length() > 254 || !email.matches("^[^\\s@]+@[^\\s@]+\\.[^\\s@]+$")) {
            return null;
        }
        return email;
    }

    /** Whether the server can send the link at all. Without a mail server only staff can hand one out. */
    private static void sendsPasswordMails(Context ctx) {
        ctx.header("Cache-Control", "no-store");
        try {
            JsonNode answer = App.api.get("/api/v1/users/forgot-password", Map.of());
            ctx.json(Map.of("available", answer.path("available").asBoolean(true)));
        } catch (ApiException e) {
            // Unknown, so the form is shown. It reports what is wrong when it is sent.
            ctx.json(Map.of("available", true));
        }
    }

    private static void forgotPassword(Context ctx) {
        String email = normalizeEmail(field(ctx, "email"));
        if (email == null) {
            ctx.status(400).json(Map.of("status", "Please enter a valid email address."));
            return;
        }

        try {
            String body = MAPPER.writeValueAsString(Map.of("email", email));
            JsonNode answer = App.api.request("POST", "/api/v1/users/forgot-password", null,
                    body, "application/json", null);
            String msg = answer != null && answer.hasNonNull("message")
                    ? answer.get("message").asText()
                    : "If an account uses that email, a password reset link has been sent.";
            ctx.header("Cache-Control", "no-store");
            ctx.json(Map.of("status", "success", "message", msg));
        } catch (ApiException e) {
            if (e.getStatus() == 503) {
                ctx.status(503).json(Map.of("status", e.getMessage().isBlank()
                        ? "Password reset emails are not available right now."
                        : e.getMessage()));
                return;
            }
            if (e.getStatus() >= 400 && e.getStatus() < 500 && e.getStatus() != 404) {
                ctx.status(e.getStatus()).json(Map.of("status", e.getMessage()));
                return;
            }
            ctx.header("Cache-Control", "no-store");
            ctx.json(Map.of("status", "success",
                    "message", "If an account uses that email, a password reset link has been sent."));
        } catch (Exception e) {
            ctx.status(500).json(Map.of("status", "Could not process the request."));
        }
    }

    private static void logout(Context ctx) {
        // Read before the session is gone, so plugins learn who left.
        UserSession session = Auth.current(ctx);

        Auth.destroy(ctx);

        PluginUser user = session == null ? null : new PluginUser(session.getUserId(),
                session.getUsername(), session.getPrivileges(), null);

        PluginService.events().publish(new Events.Logout(ctx, user));

        ctx.json(Map.of("status", "success"));
    }

    /**
     * Reads a field from a JSON body, falling back to a form post, so the
     * login form keeps working even without JavaScript.
     */
    private static String field(Context ctx, String name) {
        String form = ctx.formParam(name);

        if (form != null) {
            return form;
        }

        String body = ctx.body();

        if (body == null || body.isBlank()) {
            return null;
        }

        try {
            JsonNode node = MAPPER.readTree(body).path(name);
            return node.isMissingNode() || node.isNull() ? null : node.asText();
        } catch (Exception e) {
            return null;
        }
    }
}
