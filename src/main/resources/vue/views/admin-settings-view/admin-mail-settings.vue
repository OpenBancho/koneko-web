<template id="admin-mail-settings">
    <section class="card settings-group">
        <h2>Mail server</h2>
        <switch-row v-model="mail.enabled" label="Send emails"
            hint="Players can then reset their password by email, and new players confirm their address before they can play."></switch-row>
        <p class="muted small" v-if="!mail.enabled">Everything else works without it. For a new password, open the player and choose
            <strong>Password link</strong>.</p>

        <template v-else>
            <p class="muted small">Your mail provider lists these under SMTP. Gmail needs an app password.</p>
            <div class="settings-pair">
                <label class="field">
                    <span class="field-label">Server</span>
                    <input class="filter-input" type="text" v-model.trim="mail.host" maxlength="253" placeholder="smtp.example.com"
                        autocapitalize="none" spellcheck="false" required>
                </label>
                <label class="field">
                    <span class="field-label">Port</span>
                    <input class="filter-input" type="number" min="1" max="65535" v-model.number="mail.port" required>
                </label>
            </div>
            <div class="settings-pair">
                <label class="field">
                    <span class="field-label">User name</span>
                    <input class="filter-input" type="text" v-model.trim="mail.user" maxlength="300" autocomplete="off"
                        autocapitalize="none" spellcheck="false">
                </label>
                <label class="field">
                    <span class="field-label">Password</span>
                    <input class="filter-input" type="password" v-model="mail.password" maxlength="300" autocomplete="new-password"
                        :placeholder="mail.has_password ? 'Saved, leave empty to keep it' : ''">
                </label>
            </div>
            <div class="settings-pair">
                <label class="field">
                    <span class="field-label">Sender</span>
                    <input class="filter-input" type="email" v-model.trim="mail.from" maxlength="300" :placeholder="sender">
                </label>
                <label class="field">
                    <span class="field-label">Encryption</span>
                    <select-box><select v-model="mail.security">
                        <option value="">Automatic</option>
                        <option value="starttls">STARTTLS</option>
                        <option value="ssl">SSL/TLS</option>
                        <option value="none">None</option>
                    </select></select-box>
                </label>
            </div>
            <p class="form-note is-warning" v-if="mail.security === 'none'">The password and every mail travel unprotected. Only use this
                for a mail server in your own network.</p>
        </template>
    </section>

    <section class="card settings-group" v-if="mail.enabled">
        <h2>Test</h2>
        <p class="muted small">Uses what is entered above, also before you save it.</p>
        <label class="field">
            <span class="field-label">Send a test email to</span>
            <input class="filter-input" type="email" v-model.trim="address" maxlength="254" @keydown.enter.prevent="test">
        </label>
        <div>
            <button class="button button-ghost" type="button" :disabled="busy" @click="test">{{ busy ? "Sending..." : "Send test email" }}</button>
        </div>
        <p class="error" v-if="error" role="alert">{{ error }}</p>
        <p class="muted" v-else-if="sentTo" role="status">The mail server took the email to {{ sentTo }}. If it does not arrive, look in the
            spam folder.</p>
    </section>
</template>

<script>
    /** The mail server and a button that tries it out. The page around it saves. */
    app.component("admin-mail-settings", {
        template: "#admin-mail-settings",
        props: { modelValue: { type: Object, required: true } },
        data() {
            return { address: this.modelValue.test_address, busy: false, error: "", sentTo: "" };
        },
        computed: {
            mail() {
                return this.modelValue;
            },
            sender() {
                return this.mail.user.includes("@") ? this.mail.user : "noreply@" + this.$koneko.domain;
            }
        },
        methods: {
            async test() {
                if (this.busy) return;
                this.busy = true;
                this.error = "";
                this.sentTo = "";

                try {
                    await this.session("POST", "/admin/api/mail-test", { ...this.mail, to: this.address });
                    this.sentTo = this.address;
                } catch (e) {
                    this.error = e.message;
                } finally {
                    this.busy = false;
                }
            }
        }
    });
</script>
