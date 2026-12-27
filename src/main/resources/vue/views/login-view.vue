<template id="login-view">
    <div class="page">
        <site-nav></site-nav>

        <koneko-slot name="login.top"></koneko-slot>
        <koneko-slot name="page.top"></koneko-slot>

        <section class="card card-narrow">
            <h2>Log in to {{ site.name }}</h2>

            <p class="muted" v-if="user">
                You are already logged in as {{ user.name }}.
                <a :href="'/u/' + user.id">Go to your profile</a>.
            </p>

            <form v-else-if="challenge" @submit.prevent="verify">
                <p class="muted small">
                    Enter the 6-digit code from your authenticator app to finish logging in. Lost your phone? Use one of your backup codes.
                </p>

                <label>
                    Authenticator code
                    <input type="text" v-model="totpCode" autocomplete="one-time-code"
                        maxlength="9" placeholder="000000" required>
                </label>

                <p class="error" v-if="error">{{ error }}</p>

                <button class="button" type="submit" :disabled="busy">
                    {{ busy ? "Verifying..." : "Verify" }}
                </button>
                <button class="button button-ghost" type="button" :disabled="busy" @click="cancelVerify">
                    Back
                </button>
            </form>

            <div v-else-if="forgotOpen && !forgotByMail">
                <p>This server does not send emails. Ask a member of staff for a link to choose a new password.</p>
                <button class="button button-ghost" type="button" @click="closeForgot">Back to login</button>
            </div>

            <form v-else-if="forgotOpen" @submit.prevent="submitForgot">
                <p class="muted small">
                    Enter your account's email address to receive a password reset link.
                </p>

                <label>
                    Email address
                    <input type="email" v-model="forgotEmail" autocomplete="email" required>
                </label>

                <p class="form-note" v-if="forgotNotice" role="status">{{ forgotNotice }}</p>
                <p class="error" v-if="error">{{ error }}</p>

                <button class="button" type="submit" :disabled="busy">
                    {{ busy ? "Sending..." : "Send reset link" }}
                </button>
                <button class="button button-ghost" type="button" :disabled="busy" @click="closeForgot">
                    Back to login
                </button>
            </form>

            <form v-else @submit.prevent="submit">
                <label>
                    Username
                    <input type="text" v-model="username" autocomplete="username" required>
                </label>

                <label>
                    Password
                    <input type="password" v-model="password" autocomplete="current-password" required>
                </label>

                <p class="error" v-if="error">{{ error }}</p>

                <button class="button" type="submit" :disabled="busy">
                    {{ busy ? "Logging in..." : "Log in" }}
                </button>
                <button class="button button-ghost" type="button" :disabled="busy" @click="openForgot">
                    Forgot password?
                </button>
            </form>

            <p class="muted small" v-if="registration.enabled">
                No account yet? <a href="/register">Create one</a>.
                You can also register from inside the game: start osu! with
                <code>-devserver {{ domain }}</code>.
            </p>

            <p class="muted small" v-else>
                Accounts are created in game. Start osu! with
                <code>-devserver {{ domain }}</code> and use <code>!register</code>,
                or ask on the Discord.
            </p>
        </section>

                <koneko-slot name="page.bottom"></koneko-slot>
        <koneko-slot name="login.bottom"></koneko-slot>

        <site-footer></site-footer>
    </div>
</template>

<script>
    app.component("login-view", {
        template: "#login-view",
        data: () => ({
            username: "",
            password: "",
            challenge: "",
            totpCode: "",
            forgotOpen: false,
            forgotByMail: true,
            forgotEmail: "",
            forgotNotice: "",
            error: "",
            busy: false
        }),
        computed: {
            site() {
                return this.$koneko.site || {};
            },
            user() {
                return this.$koneko.user;
            },
            domain() {
                return this.$koneko.domain;
            },
            registration() {
                return this.$koneko.registration || { enabled: false };
            }
        },
        methods: {
            async submit() {
                this.busy = true;
                this.error = "";

                try {
                    const response = await fetch("/auth/login", {
                        method: "POST",
                        headers: { "Content-Type": "application/json" },
                        body: JSON.stringify({ username: this.username, password: this.password })
                    });

                    const body = await response.json();

                    if (!response.ok) {
                        this.error = body.status || "Login failed.";
                        return;
                    }

                    if (body.status === "two_factor_required" && body.challenge) {
                        this.challenge = body.challenge;
                        this.totpCode = "";
                        return;
                    }

                    // A full reload is deliberate: the session cookie is set,
                    // so the next page load gets a state with the user in it.
                    window.location.href = "/u/" + body.user.id;
                } catch (e) {
                    this.error = "The server could not be reached.";
                } finally {
                    this.busy = false;
                }
            },
            async verify() {
                this.busy = true;
                this.error = "";

                try {
                    const response = await fetch("/auth/login/verify", {
                        method: "POST",
                        headers: { "Content-Type": "application/json" },
                        body: JSON.stringify({ challenge: this.challenge, code: this.totpCode })
                    });

                    const body = await response.json();

                    if (!response.ok) {
                        this.error = body.status || "Verification failed.";
                        return;
                    }

                    window.location.href = "/u/" + body.user.id;
                } catch (e) {
                    this.error = "The server could not be reached.";
                } finally {
                    this.busy = false;
                }
            },
            cancelVerify() {
                this.challenge = "";
                this.totpCode = "";
                this.error = "";
            },
            async openForgot() {
                this.forgotNotice = "";
                this.error = "";
                try {
                    this.forgotByMail = (await this.session("GET", "/auth/forgot-password")).available;
                } catch (e) {
                    // The form says what is wrong when it is sent.
                    this.forgotByMail = true;
                }
                this.forgotOpen = true;
            },
            closeForgot() {
                this.forgotOpen = false;
                this.forgotNotice = "";
                this.error = "";
            },
            async submitForgot() {
                this.busy = true;
                this.error = "";
                this.forgotNotice = "";
                try {
                    const response = await fetch("/auth/forgot-password", {
                        method: "POST",
                        headers: { "Content-Type": "application/json" },
                        body: JSON.stringify({ email: this.forgotEmail })
                    });
                    const body = await response.json();
                    if (!response.ok) {
                        this.error = body.status || "Could not send reset email.";
                        return;
                    }
                    this.forgotNotice = body.message || "If an account uses that email, a reset link has been sent.";
                } catch (e) {
                    this.error = "The server could not be reached.";
                } finally {
                    this.busy = false;
                }
            }
        },
        created() {
            this.setTitle("Log in");
            if (new URLSearchParams(window.location.search).has("forgot")) this.openForgot();
        }
    });
</script>
