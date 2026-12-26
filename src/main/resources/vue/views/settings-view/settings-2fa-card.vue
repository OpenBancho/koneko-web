<template id="settings-2fa-card">
    <section class="card">
        <h3>Two-factor authentication</h3>

        <template v-if="enabled">
            <p class="muted small">
                On. Logging in from a computer this account has not been used on before
                opens a page in your browser asking for a code from your app; the game
                lets you in once you have entered it.
            </p>

            <form class="stack" @submit.prevent="disable">
                <label class="field">
                    <span class="field-label">Current password</span>
                    <input class="filter-input" type="password"
                        v-model="current_password"
                        autocomplete="current-password" required>
                </label>

                <p class="error" v-if="error">{{ error }}</p>
                <p class="muted small" v-if="notice">{{ notice }}</p>

                <button class="button button-danger" type="submit" :disabled="busy">
                    Turn off
                </button>
            </form>
        </template>

        <template v-else-if="setup">
            <p class="muted small">
                Scan this with Google Authenticator, Aegis, or any other authenticator
                app, then type the six digits it shows to finish.
            </p>

            <div class="totp-setup">
                <div class="totp-qr">
                    <img v-if="qrSource()" :src="qrSource()" alt="Setup QR code"
                        width="180" height="180">
                    <p class="muted small" v-else>
                        The QR code is unavailable. Enter the secret beside it by hand
                        instead - it is the same thing.
                    </p>
                </div>

                <div class="totp-manual">
                    <span class="field-label">Or enter it by hand</span>
                    <code class="totp-secret">{{ setup.secret_formatted }}</code>
                    <p class="muted small">
                        Time based, six digits, thirty seconds. The account name is
                        {{ accountName }}.
                    </p>
                </div>
            </div>

            <form class="stack" @submit.prevent="confirm">
                <label class="field">
                    <span class="field-label">Code from your app</span>
                    <input class="filter-input code-input" type="text" v-model="code"
                        inputmode="numeric" autocomplete="one-time-code" maxlength="7"
                        placeholder="000000" required>
                </label>

                <p class="error" v-if="error">{{ error }}</p>

                <div class="row-buttons">
                    <button class="button" type="submit" :disabled="busy">
                        Turn on
                    </button>

                    <button class="button button-ghost" type="button"
                        :disabled="busy" @click="cancel">
                        Cancel
                    </button>
                </div>
            </form>
        </template>

        <template v-else>
            <p class="muted small">
                Off. With it on, a login from an unfamiliar computer needs a code from
                an authenticator app on your phone as well as your password.
            </p>

            <p class="error" v-if="error">{{ error }}</p>
            <p class="muted small" v-if="notice">{{ notice }}</p>

            <button class="button" type="button" :disabled="busy"
                @click="start">
                Set up
            </button>
        </template>
    </section>
</template>

<script>
    app.component("settings-2fa-card", {
        template: "#settings-2fa-card",
        props: {
            accountName: { type: String, default: "" }
        },
        data: () => ({
            enabled: false,
            busy: false,
            error: "",
            notice: "",
            setup: null,
            code: "",
            current_password: ""
        }),
        methods: {
            async load() {
                try {
                    const answer = await this.session("GET", "/account/2fa");
                    this.enabled = !!(answer && answer.enabled);
                } catch (e) {
                    this.enabled = false;
                }
            },
            async start() {
                if (this.busy) return;
                this.busy = true;
                this.error = "";
                this.notice = "";
                try {
                    const answer = await this.session("POST", "/account/2fa", { action: "setup" });
                    this.setup = (answer && answer.body) || null;
                    this.code = "";
                } catch (e) {
                    this.error = e.message;
                } finally {
                    this.busy = false;
                }
            },
            qrSource() {
                const svg = this.setup && this.setup.qr_svg;
                if (!svg) return "";
                return "data:image/svg+xml;charset=utf-8," + encodeURIComponent(svg);
            },
            cancel() {
                this.setup = null;
                this.code = "";
                this.error = "";
            },
            async confirm() {
                if (this.busy) return;
                const code = this.code.replace(/[^0-9]/g, "");
                if (code.length !== 6) {
                    this.error = "The code is six digits.";
                    return;
                }
                this.busy = true;
                this.error = "";
                try {
                    await this.session("POST", "/account/2fa", { action: "enable", code: code });
                    this.setup = null;
                    this.code = "";
                    this.enabled = true;
                    this.notice = "Two-factor authentication is on.";
                } catch (e) {
                    this.error = e.message;
                } finally {
                    this.busy = false;
                }
            },
            async disable() {
                if (this.busy) return;
                this.busy = true;
                this.error = "";
                try {
                    await this.session("POST", "/account/2fa", {
                        action: "disable",
                        current_password: this.current_password
                    });
                    this.enabled = false;
                    this.current_password = "";
                    this.notice = "Two-factor authentication is off.";
                } catch (e) {
                    this.error = e.message;
                } finally {
                    this.busy = false;
                }
            }
        },
        created() {
            this.load();
        }
    });
</script>
