<template id="settings-2fa-card">
    <section class="card settings-section">
        <div class="settings-about">
            <h3>Two-factor authentication</h3>
        </div>

        <div class="settings-fields">
            <div class="form-note" v-if="backupCodes.length">
                <p class="small">
                    <strong>Save these backup codes now.</strong> Each code can be used once if you lose
                    your authenticator app. They will not be shown again.
                </p>
                <div class="code-grid">
                    <code v-for="entry in backupCodes" :key="entry">{{ entry }}</code>
                </div>
                <div class="row-buttons">
                    <button class="button button-small button-ghost" type="button" @click="copyBackupCodes">
                        {{ backupCopied ? "Copied" : "Copy codes" }}
                    </button>
                    <button class="button button-small button-ghost" type="button" @click="backupCodes = []">
                        I saved them
                    </button>
                </div>
            </div>

            <template v-if="enabled">
                <p class="muted small">
                    On. Logging in from a computer this account has not been used on before
                    opens a page in your browser asking for a code from your app; the game
                    lets you in once you have entered it.
                </p>

                <p class="muted small" v-if="backupRemaining !== null">
                    Backup codes remaining: <strong>{{ backupRemaining }}</strong>
                </p>

                <form class="stack" @submit.prevent="regenerate">
                    <label class="field">
                        <span class="field-label">Current password</span>
                        <input class="filter-input" type="password"
                            v-model="regen_password"
                            autocomplete="current-password" required>
                    </label>

                    <label class="field">
                        <span class="field-label">Authenticator or backup code</span>
                        <input class="filter-input code-input" type="text" v-model="regen_code"
                            autocomplete="one-time-code" maxlength="16"
                            placeholder="000000" required>
                    </label>

                    <button class="button button-ghost" type="submit" :disabled="busy">
                        Regenerate backup codes
                    </button>
                </form>

                <form class="stack" @submit.prevent="disable">
                    <label class="field">
                        <span class="field-label">Current password</span>
                        <input class="filter-input" type="password"
                            v-model="current_password"
                            autocomplete="current-password" required>
                    </label>

                    <label class="field">
                        <span class="field-label">Authenticator or backup code</span>
                        <input class="filter-input code-input" type="text" v-model="disable_code"
                            autocomplete="one-time-code" maxlength="16"
                            placeholder="000000" required>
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

            <hr class="settings-split">

            <h3>IRC token</h3>
            <p class="muted small">
                Use a personal IRC token instead of your account password when connecting with an IRC client.
            </p>

            <p class="muted small" v-if="irc.loaded">
                Status: <strong>{{ irc.active ? "Active" : "None" }}</strong>
            </p>

            <div class="form-note" v-if="irc.issued">
                <p class="small"><strong>Copy this IRC token now</strong> — it will not be shown again.</p>
                <p class="admin-reset-row">
                    <input class="admin-reset-input" type="text" :value="irc.issued" readonly @focus="$event.target.select()">
                    <button class="button button-small button-ghost" type="button" @click="copyIrcToken">
                        {{ irc.copied ? "Copied" : "Copy" }}
                    </button>
                </p>
            </div>

            <p class="error" v-if="irc.error">{{ irc.error }}</p>
            <p class="muted small" v-if="irc.notice">{{ irc.notice }}</p>

            <div class="row-buttons">
                <button class="button" type="button" :disabled="irc.busy" @click="ircAction('generate')">
                    {{ irc.active ? "Rotate token" : "Generate token" }}
                </button>
                <button class="button button-danger" type="button" v-if="irc.active"
                    :disabled="irc.busy" @click="ircAction('revoke')">
                    Revoke
                </button>
            </div>
        </div>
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
            backupRemaining: null,
            backupCodes: [],
            backupCopied: false,
            busy: false,
            error: "",
            notice: "",
            setup: null,
            code: "",
            current_password: "",
            disable_code: "",
            regen_password: "",
            regen_code: "",
            irc: { loaded: false, active: false, busy: false, issued: "", copied: false, notice: "", error: "" }
        }),
        methods: {
            async load() {
                try {
                    const answer = await this.session("GET", "/account/2fa");
                    this.enabled = !!(answer && answer.enabled);
                    this.backupRemaining = (answer && answer.backup_codes_remaining !== undefined)
                        ? Number(answer.backup_codes_remaining)
                        : null;
                } catch (e) {
                    this.enabled = false;
                    this.backupRemaining = null;
                }
            },
            async loadIrc() {
                try {
                    const answer = await this.session("GET", "/account/irc-token");
                    this.irc.active = !!(answer && (answer.enabled || answer.active || answer.has_token));
                    this.irc.loaded = true;
                } catch (e) {
                    this.irc.loaded = false;
                }
            },
            async ircAction(action) {
                if (this.irc.busy) return;
                this.irc.busy = true;
                this.irc.error = "";
                this.irc.notice = "";
                this.irc.copied = false;
                try {
                    const answer = await this.session("POST", "/account/irc-token", { action });
                    const body = (answer && answer.body) || {};
                    if (action === "revoke") {
                        this.irc.active = false;
                        this.irc.issued = "";
                        this.irc.notice = "IRC token revoked.";
                    } else {
                        this.irc.active = true;
                        this.irc.issued = body.token || body.irc_token || "";
                        this.irc.notice = "IRC token generated.";
                    }
                } catch (e) {
                    this.irc.error = e.message || "Could not update IRC token.";
                } finally {
                    this.irc.busy = false;
                }
            },
            async copyIrcToken() {
                try {
                    await navigator.clipboard.writeText(this.irc.issued);
                    this.irc.copied = true;
                } catch (e) {
                    this.irc.copied = false;
                }
            },
            async copyBackupCodes() {
                try {
                    await navigator.clipboard.writeText(this.backupCodes.join("\n"));
                    this.backupCopied = true;
                } catch (e) {
                    this.backupCopied = false;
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
                    const answer = await this.session("POST", "/account/2fa", { action: "enable", code: code });
                    const body = (answer && answer.body) || {};
                    this.backupCodes = Array.isArray(body.backup_codes) ? body.backup_codes : [];
                    this.backupCopied = false;
                    this.backupRemaining = this.backupCodes.length || this.backupRemaining;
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
            async regenerate() {
                if (this.busy) return;
                this.busy = true;
                this.error = "";
                this.notice = "";
                try {
                    const answer = await this.session("POST", "/account/2fa", {
                        action: "regenerate_codes",
                        current_password: this.regen_password,
                        code: this.regen_code.trim()
                    });
                    const body = (answer && answer.body) || {};
                    this.backupCodes = Array.isArray(body.backup_codes) ? body.backup_codes : [];
                    this.backupCopied = false;
                    this.backupRemaining = this.backupCodes.length;
                    this.regen_password = "";
                    this.regen_code = "";
                    this.notice = "New backup codes generated.";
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
                        current_password: this.current_password,
                        code: this.disable_code.trim()
                    });
                    this.enabled = false;
                    this.backupCodes = [];
                    this.backupRemaining = null;
                    this.current_password = "";
                    this.disable_code = "";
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
            this.loadIrc();
        }
    });
</script>
