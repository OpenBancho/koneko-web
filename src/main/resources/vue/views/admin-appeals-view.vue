<template id="admin-appeals-view">
    <div class="admin-page">
        <header class="admin-head">
            <h1>Restriction appeals</h1>
            <p class="muted" v-if="appeals.length">
                {{ fmtNumber(appeals.length) }} {{ appeals.length === 1 ? "appeal" : "appeals" }}
            </p>
        </header>

        <section class="card">
            <div class="skeleton-rows" v-if="loading">
                <div class="skeleton skeleton-row" v-for="n in 4" :key="n"></div>
            </div>

            <template v-else>
                <p class="muted" v-if="error">{{ error }}</p>
                <p class="muted" v-else-if="!appeals.length">No appeals waiting for review.</p>

                <div class="admin-request-list" v-else>
                    <article class="admin-request" v-for="appeal in appeals" :key="appeal.id">
                        <div class="admin-request-text">
                            <span class="admin-request-title">
                                <a :href="'/admin/players/' + (appeal.user_id || appeal.userid)">
                                    {{ appeal.username || appeal.name || ("Player #" + (appeal.user_id || appeal.userid)) }}
                                </a>
                                <span class="badge">{{ appeal.status || "pending" }}</span>
                            </span>
                            <span class="admin-request-meta">
                                {{ appeal.reason || appeal.message || "" }}
                            </span>
                            <span class="admin-request-meta muted" v-if="appeal.created_at">
                                Submitted {{ fmtRelative(appeal.created_at) }}
                            </span>
                        </div>

                        <div class="admin-request-actions" v-if="can('restrict') && ((appeal.status || 'open') === 'open' || appeal.status === 'pending')">
                            <button class="button button-small" type="button" :disabled="busy === appeal.id"
                                @click="resolve(appeal, 'approve')">Approve</button>
                            <button class="button button-small button-danger" type="button" :disabled="busy === appeal.id"
                                @click="resolve(appeal, 'reject')">Reject</button>
                        </div>
                    </article>
                </div>
            </template>
        </section>
    </div>
</template>

<script>
    app.component("admin-appeals-view", {
        template: "#admin-appeals-view",
        props: {
            can: { type: Function, default: () => () => false }
        },
        data: () => ({
            loading: true,
            error: "",
            appeals: [],
            busy: 0
        }),
        methods: {
            async load() {
                this.loading = true;
                try {
                    const answer = await this.session("GET", "/admin/api/appeals");
                    this.appeals = (answer && (answer.appeals || answer.results)) || [];
                    this.error = "";
                } catch (e) {
                    this.error = e.message || "Could not load appeals.";
                } finally {
                    this.loading = false;
                }
            },
            async resolve(appeal, action) {
                const note = await this.ask({ title: action === "approve" ? "Approve this appeal?" : "Reject this appeal?",
                    input: "Note for the player", optional: true, confirm: action === "approve" ? "Approve" : "Reject",
                    danger: action !== "approve" });
                if (note === null) return;
                this.busy = appeal.id;
                try {
                    await this.session("POST", "/admin/api/appeals/resolve", {
                        id: appeal.id,
                        decision: action,
                        note: note.trim()
                    });
                    this.appeals = this.appeals.filter(row => row.id !== appeal.id);
                } catch (e) {
                    this.toast(e.message || "Could not resolve appeal.", "error");
                } finally {
                    this.busy = 0;
                }
            }
        },
        created() {
            this.setTitle("Appeals");
            this.load();
        }
    });
</script>
