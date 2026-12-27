<template id="restrictions-view">
    <div class="page">
        <site-nav></site-nav>
        <page-head title="Help" icon="fas fa-life-ring" section="help"></page-head>

        <koneko-slot name="page.top"></koneko-slot>

        <section class="card doc-page">
            <p class="muted" v-if="loading">Loading...</p>

            <p class="error" v-else-if="failed">
                This page could not be loaded.
                <a v-if="discord" :href="discord" target="_blank" rel="noopener">Ask on our Discord
                    server</a><span v-else>Ask on our Discord server</span> if you need help with a
                restricted account.
            </p>

            <!-- The document is rendered on the server from the .md file and
                 escaped there, so nothing a document says can bring markup of
                 its own onto the page. -->
            <div class="doc-body" v-else v-html="html"></div>
        </section>

        <section class="card" v-if="user && user.restricted">
            <h2>Appeal restriction</h2>

            <p class="muted" v-if="appeal.loading">Loading appeal status&hellip;</p>
            <template v-else>
                <div class="form-note" v-if="appeal.current">
                    <p class="small">
                        <strong>Status:</strong> {{ appeal.current.status || "pending" }}
                        <template v-if="appeal.current.created_at">
                            &middot; submitted {{ fmtRelative(appeal.current.created_at) }}
                        </template>
                    </p>
                    <p class="small" v-if="appeal.current.reason || appeal.current.message">
                        {{ appeal.current.reason || appeal.current.message }}
                    </p>
                    <p class="small muted" v-if="appeal.current.resolution_note || appeal.current.staff_note">
                        Staff note: {{ appeal.current.resolution_note || appeal.current.staff_note }}
                    </p>
                </div>

                <form class="stack" v-if="!appeal.current || appeal.current.status === 'rejected' || appeal.current.status === 'denied'"
                    @submit.prevent="submitAppeal">
                    <label class="field">
                        <span class="field-label">Why should your restriction be lifted?</span>
                        <textarea class="filter-input" rows="5" maxlength="2000" v-model="appeal.message"
                            placeholder="Explain honestly what happened and why you should be unrestricted." required></textarea>
                    </label>
                    <p class="error" v-if="appeal.error">{{ appeal.error }}</p>
                    <p class="form-note" v-if="appeal.notice">{{ appeal.notice }}</p>
                    <button class="button" type="submit" :disabled="appeal.busy">
                        {{ appeal.busy ? "Submitting..." : "Submit appeal" }}
                    </button>
                </form>
            </template>
        </section>

        <koneko-slot name="page.bottom"></koneko-slot>

        <site-footer></site-footer>
    </div>
</template>

<script>
    app.component("restrictions-view", {
        template: "#restrictions-view",
        data: () => ({
            loading: true,
            failed: false,
            html: "",
            appeal: { loading: false, busy: false, current: null, message: "", error: "", notice: "" }
        }),
        computed: {
            discord() {
                return ((this.$koneko.site || {}).links || {}).discord;
            },
            user() {
                return this.$koneko.user;
            }
        },
        methods: {
            async loadAppeal() {
                if (!this.user || !this.user.restricted) return;
                this.appeal.loading = true;
                try {
                    const body = await this.session("GET", "/account/appeal");
                    this.appeal.current = (body && (body.latest || body.appeal)) || null;
                } catch (e) {
                    // no appeal yet or unavailable
                } finally {
                    this.appeal.loading = false;
                }
            },
            async submitAppeal() {
                const message = (this.appeal.message || "").trim();
                if (!message || this.appeal.busy) return;
                this.appeal.busy = true;
                this.appeal.error = "";
                this.appeal.notice = "";
                try {
                    const answer = await this.session("POST", "/account/appeal", { message, reason: message });
                    this.appeal.current = (answer && answer.body && answer.body.appeal)
                        || { status: "open", reason: message };
                    this.appeal.message = "";
                    this.appeal.notice = "Your appeal has been submitted for staff review.";
                } catch (e) {
                    this.appeal.error = e.message || "Could not submit your appeal.";
                } finally {
                    this.appeal.busy = false;
                }
            }
        },
        async created() {
            this.setTitle("Account restrictions");
            this.loadAppeal();

            const cached = this.fastLoad("docs:restrictions");

            if (cached) {
                this.html = cached.html;
                this.loading = false;
            }

            try {
                // Not an API call: the document lives in this service, next to
                // the component that shows it.
                const body = await this.session("GET", "/data/docs/restrictions");

                this.html = body.html || "";
                this.fastSave("docs:restrictions", { html: this.html });
            } catch (e) {
                this.failed = !this.html;
            } finally {
                this.loading = false;
            }
        }
    });
</script>
