<template id="admin-server-view">
    <div class="admin-page">
        <header class="admin-head">
            <h1>Server</h1>
            <p class="muted">{{ summary }}</p>
            <button class="button button-ghost button-small" type="button" :disabled="loading" @click="load">
                <i class="fas fa-sync-alt" aria-hidden="true"></i> Refresh</button>
        </header>

        <section class="card" v-if="!services">
            <load-state :loading="loading" :failed="error" :rows="6" @retry="load"></load-state>
        </section>

        <template v-else>
            <p class="form-note is-warning" v-if="error" role="alert">{{ error }}</p>

            <div class="service-list">
                <article class="card service" v-for="service in cards" :key="service.id">
                    <header class="service-head">
                        <span class="service-icon" aria-hidden="true"><i :class="service.icon"></i></span>
                        <div class="service-name">
                            <h2>{{ service.name }}</h2>
                            <p class="muted small">{{ service.role }}</p>
                        </div>
                        <span class="service-state" :class="'is-' + service.state">{{ service.stateLabel }}</span>
                    </header>

                    <p class="muted" v-if="service.problem">{{ service.problem }}</p>

                    <template v-if="service.stats.uptime_ms">
                        <div class="service-meters">
                            <div v-for="meter in service.meters" :key="meter.label">
                                <div class="service-meter-text">
                                    <span>{{ meter.label }}</span>
                                    <span>{{ meter.text }}</span>
                                </div>
                                <div class="admin-meter" role="meter" :aria-label="service.name + ': ' + meter.label"
                                    aria-valuemin="0" aria-valuemax="100" :aria-valuenow="meter.percent">
                                    <div class="admin-meter-fill" :class="{ 'is-hot': meter.percent > 85 }"
                                        :style="{ width: meter.percent + '%' }"></div>
                                </div>
                            </div>
                        </div>
                    </template>

                    <dl class="service-facts" v-if="service.facts.length">
                        <div v-for="fact in service.facts" :key="fact.label">
                            <dt>{{ fact.label }}</dt>
                            <dd>{{ fact.value }}</dd>
                        </div>
                    </dl>
                </article>
            </div>

            <section class="card" v-if="services.bancho.registered_players !== undefined">
                <h2>Accounts and machine</h2>
                <dl class="service-facts">
                    <div v-for="fact in machine" :key="fact.label">
                        <dt>{{ fact.label }}</dt>
                        <dd>{{ fact.value }}</dd>
                    </div>
                </dl>
            </section>

            <section class="card" v-if="can('alert')">
                <h2>Server alert</h2>
                <p class="muted small">Sends a notification to every player currently online in game.</p>
                <form class="filters" @submit.prevent="sendAlert">
                    <label class="field field-grow">
                        <span class="field-label">Message</span>
                        <input class="filter-input" type="text" v-model="alert.message"
                            placeholder="Announcement message" maxlength="500" required>
                    </label>
                    <button class="button button-small" type="submit" :disabled="alert.busy">
                        {{ alert.busy ? "Sending..." : "Send alert" }}
                    </button>
                </form>
                <p class="form-note" v-if="alert.notice" role="status">{{ alert.notice }}</p>
                <p class="form-note is-warning" v-if="alert.error" role="alert">{{ alert.error }}</p>
            </section>
        </template>
    </div>
</template>

<script>
    /** The three servers right now. There is no history here: it answers "is something down or slow?". */
    app.component("admin-server-view", {
        template: "#admin-server-view",
        props: {
            can: { type: Function, default: () => () => false }
        },
        data: () => ({
            loading: true,
            error: "",
            services: null,
            timer: null,
            alert: { message: "", busy: false, notice: "", error: "" }
        }),
        computed: {
            cards() {
                const { bancho, lazer, website } = this.services;

                return [
                    this.card("bancho", "bancho.jar", "osu!(stable), chat and the API", "fas fa-satellite-dish", bancho, [
                        ["Players online", bancho.online_players], ["Multiplayer matches", bancho.multiplayer_matches],
                        ["Chat channels", bancho.chat_channels]
                    ]),
                    this.card("lazer", "lazer.jar", "osu!(lazer)", "fas fa-bolt", lazer, [
                        ["Players online", lazer.lazer_players], ["Open rooms", lazer.rooms],
                        ["Clients", { strict: "Anticheat only", nonstrict: "Every client" }[lazer.client_mode]]
                    ]),
                    this.card("website", "koneko-web", "This website", "fas fa-globe", website, [
                        ["Signed-in sessions", website.sessions]
                    ])
                ];
            },
            summary() {
                if (!this.services) return "bancho.jar, lazer.jar and the website.";

                const used = this.cards.filter(card => card.state !== "off");
                const running = used.filter(card => card.state === "running").length;

                return running === used.length ? "Everything is running." : running + " of " + used.length + " servers are running.";
            },
            machine() {
                const stats = this.services.bancho;

                return this.facts([
                    ["Registered", stats.registered_players], ["Restricted", stats.restricted_players],
                    ["Silenced", stats.silenced_players], ["Processor cores", stats.cpu_cores],
                    ["Processor use of the machine", stats.cpu_system >= 0 ? this.percent(stats.cpu_system) + "%" : undefined],
                    ["System", stats.os]
                ]);
            }
        },
        methods: {
            card(id, name, role, icon, stats, own) {
                const labels = { running: "Running", down: "Not reachable", refused: "Refused", off: "Not linked" };
                const problems = {
                    down: "It did not answer. Check that it is started and that the address in the .env of the website is right.",
                    refused: id === "lazer" ? "It runs, but does not accept the website's key. LAZER_API_KEY here and STAFF_API_KEYS of lazer.jar must match."
                        : "It runs, but refused to show its numbers. An older version may be installed.",
                    off: "Set LAZER_API_URL and LAZER_API_KEY in the .env of the website to link it."
                };
                const meters = [{ label: "Memory", percent: this.percent(stats.heap_used / stats.heap_max),
                    text: this.mb(stats.heap_used) + " of " + this.mb(stats.heap_max) }];

                if (stats.cpu_process >= 0) {
                    const percent = this.percent(stats.cpu_process);
                    meters.push({ label: "Processor", percent, text: percent + "%" });
                }

                return { id, name, role, icon, stats, meters, state: stats.state, stateLabel: labels[stats.state],
                    problem: problems[stats.state] || (stats.uptime_ms ? "" : "Set LAZER_API_KEY to see its numbers."),
                    facts: stats.state !== "running" ? [] : this.facts(own.concat([
                        ["Uptime", stats.uptime_ms && this.duration(stats.uptime_ms)],
                        ["Answered in", stats.answered_ms !== undefined ? this.fmtNumber(stats.answered_ms) + " ms" : undefined],
                        ["Threads", stats.threads], ["Version", stats.version], ["Java", stats.java_version]
                    ])) };
            },
            /** Leaves out what a server did not say. */
            facts(rows) {
                return rows.filter(([, value]) => value !== undefined && value !== null && value !== "")
                    .map(([label, value]) => ({ label, value: typeof value === "number" ? this.fmtNumber(value) : value }));
            },
            percent(share) {
                return Math.min(100, Math.round((share || 0) * 100));
            },
            mb(bytes) {
                return bytes >= 1073741824 ? this.fmtDecimal(bytes / 1073741824, 1) + " GB" : Math.round((bytes || 0) / 1048576) + " MB";
            },
            duration(ms) {
                const minutes = Math.floor(ms / 60000);
                const hours = Math.floor(minutes / 60);

                if (hours >= 24) return Math.floor(hours / 24) + " d " + hours % 24 + " h";

                return hours ? hours + " h " + minutes % 60 + " min" : minutes + " min";
            },
            async load() {
                this.loading = true;

                try {
                    this.services = await this.session("GET", "/admin/api/services");
                    this.error = "";
                } catch (e) {
                    this.error = e.message || "The numbers could not be loaded.";
                } finally {
                    this.loading = false;
                }
            },
            async sendAlert() {
                const message = (this.alert.message || "").trim();
                if (!message || this.alert.busy) return;

                this.alert.busy = true;
                this.alert.notice = "";
                this.alert.error = "";

                try {
                    const answer = await this.session("POST", "/admin/api/alert", { message });
                    const delivered = answer && answer.body ? answer.body.delivered : undefined;
                    this.alert.message = "";
                    this.alert.notice = delivered !== undefined
                        ? "Alert sent to " + this.fmtNumber(delivered) + " online player" + (delivered === 1 ? "" : "s") + "."
                        : "Alert sent.";
                } catch (e) {
                    this.alert.error = e.message || "The alert could not be sent.";
                } finally {
                    this.alert.busy = false;
                }
            }
        },
        created() {
            this.setTitle("Server");
            this.load();
            // Not while the tab is in the background or an answer is still on its way.
            this.timer = window.setInterval(() => { if (!document.hidden && !this.loading) this.load(); }, 5000);
        },
        unmounted() {
            window.clearInterval(this.timer);
        }
    });
</script>
