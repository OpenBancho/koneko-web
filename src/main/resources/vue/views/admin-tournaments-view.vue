<template id="admin-tournaments-view">
    <div class="admin-page">
        <load-state v-if="loading || error" :loading="loading" :failed="error" :rows="4" @retry="load"></load-state>

        <template v-else>
            <header class="admin-head">
                <h1>Tournaments</h1>
                <p class="muted">Whoever loses a match is out. A referee starts a match in its room with <code>!mp bracket</code> and its number; the points
                    then come here by themselves.</p>
                <button class="button button-small" type="button" @click="edit(null)">Create tournament</button>
            </header>

            <section class="card">
                <p class="muted" v-if="!cups.length">No tournaments yet.</p>

                <div class="admin-group" v-for="cup in cups" :key="cup.id">
                    <div class="admin-group-main">
                        <strong><a :href="'/tournaments/cup/' + cup.id">{{ cup.name }}</a></strong>
                        <span class="muted small">{{ states[cup.state] }}, {{ cup.teams }} {{ cup.team_size > 1 ? "teams" : "players" }}</span>
                    </div>

                    <div class="admin-group-side">
                        <button class="button button-ghost button-small" type="button" :aria-expanded="opened === cup.id ? 'true' : 'false'"
                            @click="toggle(cup)">{{ opened === cup.id ? "Close" : "Manage" }}</button>
                        <button class="button button-ghost button-small" type="button" @click="edit(cup)">Edit</button>
                        <button class="button button-ghost button-small button-danger" type="button" @click="askDelete(cup)">Delete</button>
                    </div>

                    <div class="admin-pool-maps" v-if="opened === cup.id">
                        <p class="form-error" v-if="problem && !dialog" role="alert">{{ problem }}</p>
                        <div class="skeleton skeleton-row" v-if="!details"></div>

                        <template v-else-if="isOpen">
                            <p>
                                <button class="button button-ghost button-small" type="button" :disabled="busy"
                                    @click="run({ action: cup.state === 'draft' ? 'open' : 'hide' })">{{ cup.state === "draft" ? "Open the sign-up" : "Hide it again" }}</button>
                                <button class="button button-small" type="button" :disabled="busy || details.teams.length < 2" @click="askDraw">Draw the bracket</button>
                            </p>

                            <form class="admin-pool-add" @submit.prevent="add">
                                <label v-if="cup.team_size > 1">
                                    <span class="field-label">Team</span>
                                    <input class="filter-input" type="text" v-model.trim="team" maxlength="40" autocomplete="off">
                                </label>
                                <label class="admin-pool-link">
                                    <span class="field-label">{{ cup.team_size > 1 ? "Players, separated by commas" : "Player" }}</span>
                                    <input class="filter-input" type="text" v-model.trim="players" autocomplete="off">
                                </label>
                                <button class="button button-small" type="submit" :disabled="busy || !players">Add</button>
                            </form>

                            <p v-for="entry in details.teams" :key="entry.id">{{ entry.name }}
                                <span class="muted small" v-if="cup.team_size > 1">{{ entry.players.map(player => player.name).join(", ") }}</span>
                                <button class="link-button" type="button" :disabled="busy" @click="run({ action: 'remove_team', team_id: entry.id })">Remove</button></p>
                        </template>

                        <template v-else>
                            <tournament-bracket :tournament="details" v-slot="{ match }">
                                <template v-if="match.team1 && match.team2">
                                    <span>Number {{ match.id }}</span>
                                    <button class="link-button" type="button" @click="enter(match)">Result</button>
                                    <button class="link-button" type="button" v-if="!match.winner" @click="schedule(match)">Time</button>
                                    <a :href="'/tournaments/overlay/' + match.id" target="_blank" rel="noopener">Stream</a>
                                </template>
                            </tournament-bracket>
                            <p><button class="button button-ghost button-small button-danger" type="button" :disabled="busy" @click="askUndraw">Take the bracket back</button></p>
                        </template>
                    </div>
                </div>
            </section>
        </template>

        <admin-action-dialog :open="!!dialog" :title="dialog ? dialog.title : ''" :text="dialog ? dialog.text || '' : ''"
            :fields="dialog ? dialog.fields : []" :confirm-label="dialog ? dialog.confirm : 'Confirm'"
            :danger="dialog ? !!dialog.danger : false" :busy="busy" :error="dialog ? problem : ''"
            @close="close" @submit="submit"></admin-action-dialog>
    </div>
</template>

<script>
    /** Tournaments: making them, their teams, the draw and the results. */
    app.component("admin-tournaments-view", {
        template: "#admin-tournaments-view",
        data: () => ({
            loading: true, error: "", cups: [], pools: [], opened: 0, details: null, team: "", players: "",
            dialog: null, busy: false, problem: "",
            states: { draft: "Not public", signup: "Sign-up open", running: "Running", finished: "Finished" }
        }),
        computed: {
            isOpen() {
                return ["draft", "signup"].includes(this.details.state);
            }
        },
        methods: {
            async load() {
                try {
                    const [cups, pools] = await Promise.all([this.session("GET", "/admin/api/tournaments"), this.session("GET", "/admin/api/pools")]);

                    this.cups = cups.tournaments || [];
                    this.pools = pools.pools || [];
                    this.error = "";
                } catch (e) {
                    this.error = e.message;
                } finally {
                    this.loading = false;
                }
            },
            async loadDetails() {
                const id = this.opened;
                if (!id) return;

                try {
                    const answer = await this.session("GET", "/admin/api/tournament?id=" + id);
                    if (this.opened === id) this.details = answer.tournament;
                } catch (e) {
                    this.problem = e.message;
                }
            },
            toggle(cup) {
                this.opened = this.opened === cup.id ? 0 : cup.id;
                this.details = null;
                this.problem = this.team = this.players = "";
                this.loadDetails();
            },
            async run(body) {
                this.busy = true;
                this.problem = "";

                try {
                    await this.session("POST", "/admin/api/tournaments", Object.assign({ id: this.opened }, body));
                    await Promise.all([this.load(), this.loadDetails()]);
                    return true;
                } catch (e) {
                    this.problem = e.message;
                    return false;
                } finally {
                    this.busy = false;
                }
            },
            async add() {
                if (await this.run({ action: "add_team", team: this.team, players: this.players })) this.team = this.players = "";
            },
            open(dialog) {
                this.problem = "";
                this.dialog = Object.assign({ fields: [], confirm: "Save" }, dialog);
            },
            edit(cup) {
                const now = cup || { name: "", description: "", mode: 0, team_size: 1, best_of: 7, pool_id: 0 };

                this.open({
                    body: cup ? { action: "update", id: cup.id } : { action: "create" },
                    title: cup ? "Edit " + cup.name : "Create a tournament", confirm: cup ? "Save" : "Create",
                    fields: [
                        { key: "name", label: "Name", value: now.name, required: true, maxlength: 80 },
                        { key: "description", label: "Description", type: "textarea", value: now.description, hint: "Rules, dates and prizes." },
                        { key: "mode", label: "Game mode", type: "select", value: now.mode,
                            options: ["osu!", "Taiko", "Catch", "Mania"].map((label, value) => ({ value: value, label: label })) },
                        { key: "team_size", label: "Players in a team", value: String(now.team_size), hint: "With 1, players sign up themselves." },
                        { key: "best_of", label: "Best of", value: String(now.best_of) },
                        { key: "pool_id", label: "Map pool", type: "select", value: now.pool_id || 0,
                            options: [{ value: 0, label: "None" }].concat(this.pools.map(pool => ({ value: pool.id, label: pool.name }))) }
                    ]
                });
            },
            askDelete(cup) {
                this.open({ body: { action: "delete", id: cup.id }, title: "Delete " + cup.name, danger: true, confirm: "Delete",
                    text: "Its teams and its bracket go with it. This cannot be undone." });
            },
            askDraw() {
                this.open({ body: { action: "draw" }, title: "Draw the bracket", confirm: "Draw",
                    text: "The teams are placed by the pp of their players, so that the best meet late. After that nobody can join or leave." });
            },
            askUndraw() {
                this.open({ body: { action: "undraw" }, title: "Take the bracket back", danger: true, confirm: "Take back",
                    text: "All results are lost, and teams can join and leave again." });
            },
            nameOf(id) {
                return (this.details.teams.find(team => team.id === id) || {}).name;
            },
            enter(match) {
                this.open({
                    body: { action: "result", match_id: match.id }, title: "Result of match " + match.id, text: "0 to 0 takes the result back.",
                    fields: [
                        { key: "score1", label: this.nameOf(match.team1), value: String(match.score1) },
                        { key: "score2", label: this.nameOf(match.team2), value: String(match.score2) },
                        { key: "played_id", label: "Number of the played match (optional)", value: match.match_id ? String(match.match_id) : "",
                            hint: "From the address of its page, below Community, Matches." }
                    ]
                });
            },
            schedule(match) {
                const at = match.starts_at ? new Date(match.starts_at * 1000 - new Date().getTimezoneOffset() * 60000).toISOString().slice(0, 16).replace("T", " ") : "";

                this.open({ body: { action: "schedule", match_id: match.id }, title: "Time of match " + match.id,
                    fields: [{ key: "time", label: "In your time zone", value: at, placeholder: "2027-01-31 20:00", hint: "Empty for no time." }] });
            },
            async submit(values) {
                const body = Object.assign({}, this.dialog.body, values);

                ["team_size", "best_of", "score1", "score2", "played_id"].forEach(key => { if (key in body) body[key] = Number(body[key]) || 0; });
                if (body.action === "schedule") {
                    const time = body.time.trim() ? Date.parse(body.time.trim().replace(" ", "T")) : 0;

                    if (Number.isNaN(time)) {
                        this.problem = "Write the time like 2027-01-31 20:00.";
                        return;
                    }
                    body.starts_at = Math.floor(time / 1000);
                }
                if (await this.run(body)) {
                    if (body.action === "delete" && this.opened === body.id) this.opened = 0;
                    this.dialog = null;
                }
            },
            close() {
                this.dialog = null;
                this.problem = "";
            }
        },
        created() {
            this.setTitle("Tournaments");
            this.load();
        }
    });
</script>
