<template id="admin-performance-view">
    <div class="admin-page">
        <header class="admin-head">
            <h1>Performance</h1>
            <p class="muted">How pp is calculated in osu!(stable) and osu!(lazer).</p>
        </header>

        <section class="card" v-if="!state">
            <load-state :loading="loading" :failed="failed" :rows="6" @retry="load"></load-state>
        </section>

        <template v-else>
            <p class="form-note is-warning" v-if="outdated" role="status">New plays use {{ nameOf(state.active) }}, but the scores on the server still have
                the pp of {{ nameOf(state.scores_of) }}. Recalculate all scores so that they can be compared.</p>

            <form class="card pp-systems" @submit.prevent="use">
                <h2>PP system</h2>
                <fieldset :disabled="running || !!busy">
                    <legend class="visually-hidden">PP system</legend>
                    <label class="pp-system" v-for="system in state.systems" :key="system.id"
                        :class="{ 'is-picked': picked === system.id, 'is-off': !system.available }">
                        <input type="radio" name="pp-system" :value="system.id" v-model="picked" :disabled="!system.available">
                        <span class="pp-system-name">{{ system.name }} <span class="muted">{{ system.version }}</span></span>
                        <span class="pp-system-marks">
                            <span class="badge badge-rank" v-if="system.id === state.active">Active</span>
                            <span class="badge badge-quiet" v-if="system.is_default">Default</span>
                        </span>
                        <span class="pp-system-text">{{ dates(system) }}</span>
                        <span class="pp-system-text muted" v-if="note(system)">{{ note(system) }}</span>
                    </label>
                </fieldset>
                <div class="pp-actions">
                    <button class="button" type="submit" :disabled="running || !!busy || picked === state.active">
                        {{ busy === "use" ? "Changing..." : "Use " + nameOf(picked) }}</button>
                    <p class="muted small" v-if="running">It can be changed again after the recalculation.</p>
                </div>
            </form>

            <section class="card pp-recalculation">
                <h2>Recalculate</h2>
                <p class="muted">All scores means {{ count(state.scores) }} scores of both servers, then the pp, accuracy and rank of every player.
                    Players can go on playing meanwhile.</p>

                <template v-if="running">
                    <div>
                        <div class="service-meter-text">
                            <span>{{ run.phase === "scores" ? "Scores" : "Players" }}</span>
                            <span>{{ count(progress.done) }} of {{ count(progress.total) }}</span>
                        </div>
                        <div class="admin-meter" role="progressbar" aria-label="Recalculation" aria-valuemin="0" aria-valuemax="100"
                            :aria-valuenow="progress.percent">
                            <div class="admin-meter-fill" :style="{ width: progress.percent + '%' }"></div>
                        </div>
                        <p class="muted small" v-if="remaining">{{ remaining }}</p>
                    </div>
                    <div class="pp-actions">
                        <button class="button button-ghost" type="button" :disabled="!!busy || stopping || run.phase !== 'scores'" @click="stop">
                            {{ stopping ? "Stopping..." : "Stop" }}</button>
                    </div>
                </template>

                <div class="pp-actions" v-else>
                    <button class="button" type="button" :disabled="!!busy" @click="start('recalculate')">Recalculate all scores</button>
                    <button class="button button-ghost" type="button" :disabled="!!busy" @click="start('recalculate-players')">Only players</button>
                </div>

                <p class="error" v-if="error" role="alert">{{ error }}</p>

                <template v-if="run && !running">
                    <h3>Last run</h3>
                    <p :class="run.phase === 'failed' ? 'error' : 'muted'" role="status">{{ result }}</p>
                    <dl class="service-facts">
                        <div v-for="fact in facts" :key="fact.label">
                            <dt>{{ fact.label }}</dt>
                            <dd>{{ fact.value }}</dd>
                        </div>
                    </dl>
                    <p class="muted small" v-if="run.scores_left">Scores keep their old pp when the beatmap cannot be downloaded or calculated.</p>
                </template>
            </section>
        </template>
    </div>
</template>

<script>
    /** The pp system of both servers, and calculating everything again with it. bancho.jar does the work. */
    app.component("admin-performance-view", {
        template: "#admin-performance-view",
        data: () => ({
            loading: true, failed: "", error: "",
            state: null, picked: "",
            // "use", "start" or "stop" while the server is asked for it.
            busy: "", stopping: false, timer: null
        }),
        computed: {
            run() {
                return this.state.run;
            },
            running() {
                return !!this.run && this.run.running;
            },
            outdated() {
                return !this.running && this.state.scores > 0 && this.state.scores_of !== this.state.active;
            },
            progress() {
                const scores = this.run.phase === "scores";
                const done = scores ? this.run.scores_done : this.run.players_done;
                // Somebody may set a score meanwhile.
                const total = Math.max(done, scores ? this.run.scores : this.run.players);

                return { done, total, percent: total ? Math.floor(done / total * 100) : 0 };
            },
            /** Only for the scores: the players after them take a moment. */
            remaining() {
                if (this.run.phase !== "scores" || this.progress.done < 100) return "";
                return "About " + this.time(this.run.elapsed_ms / this.progress.done * (this.progress.total - this.progress.done)) + " left";
            },
            result() {
                const by = this.run.actor ? " by " + this.run.actor : "";
                const words = {
                    done: "Finished, started" + by + ".",
                    stopped: "Stopped before the end. Only part of the scores has new pp.",
                    failed: "It ended with an error. The log of bancho.jar says why."
                };

                return words[this.run.phase] || "";
            },
            facts() {
                const run = this.run;
                const facts = [
                    { label: "Started", value: new Date(run.started_at * 1000).toLocaleString([], { dateStyle: "medium", timeStyle: "short" }) },
                    { label: "Took", value: this.time(run.elapsed_ms) }
                ];

                if (run.with_scores) {
                    facts.push(
                        { label: "System", value: this.nameOf(run.system) },
                        { label: "Scores", value: this.count(run.scores_done) },
                        { label: "Changed", value: this.count(run.scores_changed) },
                        { label: "Left as they were", value: this.count(run.scores_left) });
                }
                facts.push({ label: "Players", value: this.count(run.players_done) });
                return facts;
            }
        },
        methods: {
            nameOf(id) {
                const system = this.state.systems.find(entry => entry.id === id);

                if (!system) return id === "web_service" ? "the web service" : id;
                // There may be two versions of the same system.
                return this.state.systems.some(entry => entry !== system && entry.name === system.name)
                    ? system.name + " " + system.version : system.name;
            },
            count(value) {
                return Number(value || 0).toLocaleString();
            },
            time(ms) {
                const seconds = Math.max(1, Math.round(ms / 1000));

                if (seconds < 60) return seconds + " s";
                if (seconds < 3600) return Math.round(seconds / 60) + " min";
                return Math.floor(seconds / 3600) + " h " + Math.round(seconds % 3600 / 60) + " min";
            },
            dates(system) {
                if (!system.matches_from) return "Your own service, from the .env of bancho.jar.";

                const day = text => new Date(text + "T12:00:00").toLocaleDateString("en-GB", { day: "numeric", month: "long", year: "numeric" });

                const from = system.equal ? "Same as osu! " : "Close to osu! ";

                return system.matches_until ? from + "from " + day(system.matches_from) + " to " + day(system.matches_until)
                    : from + "since " + day(system.matches_from);
            },
            note(system) {
                if (!system.available) return "Does not run on this computer.";
                if (system.id === "web_service") return "Plays in osu!(lazer) use osu-native.";
                // The default knows every mode and steps in.
                const standIn = this.state.systems.find(entry => entry.is_default && entry.available);

                return system.modes.length < 4 ? "Only for osu!. Taiko, catch and mania use " + (standIn ? this.nameOf(standIn.id) : "osu-native") + "." : "";
            },
            async load() {
                this.loading = true;
                this.failed = "";
                try {
                    await this.refresh();
                    this.picked = this.state.active;
                } catch (e) {
                    this.failed = e.message || "unreachable";
                } finally {
                    this.loading = false;
                }
            },
            async refresh() {
                window.clearTimeout(this.timer);
                this.state = await this.session("GET", "/admin/api/performance");
                if (!this.running) this.stopping = false;
                if (this.running && !this.gone) this.timer = window.setTimeout(this.follow, 1500);
            },
            async follow() {
                try {
                    await this.refresh();
                } catch (e) {
                    // The server may be restarting; the run is then over and the next answer says so.
                    if (!this.gone) this.timer = window.setTimeout(this.follow, 5000);
                }
            },
            async act(busy, body) {
                this.busy = busy;
                this.error = "";
                try {
                    await this.session("POST", "/admin/api/performance", body);
                    await this.refresh();
                    return true;
                } catch (e) {
                    this.error = e.message;
                    return false;
                } finally {
                    this.busy = "";
                }
            },
            use() {
                return this.act("use", { action: "use", system: this.picked });
            },
            start(action) {
                return this.act("start", { action });
            },
            async stop() {
                this.stopping = true;
                if (!await this.act("stop", { action: "stop" })) this.stopping = false;
            }
        },
        created() {
            this.setTitle("Performance");
            this.load();
        },
        beforeUnmount() {
            this.gone = true;
            window.clearTimeout(this.timer);
        }
    });
</script>
