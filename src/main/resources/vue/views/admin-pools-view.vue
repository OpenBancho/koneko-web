<template id="admin-pools-view">
    <div class="admin-page">
        <load-state v-if="loading || error" :loading="loading" :failed="error" :rows="4" @retry="load"></load-state>

        <template v-else>
            <header class="admin-head">
                <h1>Map pools</h1>
                <p class="muted">A pool stays secret until you release it. In a match, a referee loads it with <code>!mp loadpool</code>.</p>
                <button class="button button-small" type="button" @click="edit(null)">Create pool</button>
            </header>

            <section class="card">
                <p class="muted" v-if="!pools.length">No map pools yet.</p>

                <div class="admin-group" v-for="pool in pools" :key="pool.id">
                    <div class="admin-group-main">
                        <strong>{{ pool.name }}</strong>
                        <span class="muted small">{{ pool.released ? "Released" : "Secret" }}</span>
                    </div>

                    <div class="admin-group-side">
                        <button class="button button-ghost button-small" type="button" :aria-expanded="opened === pool.id ? 'true' : 'false'"
                            @click="toggle(pool)">{{ opened === pool.id ? "Hide beatmaps" : "Beatmaps (" + pool.maps + ")" }}</button>
                        <button class="button button-ghost button-small" type="button" :disabled="busy"
                            @click="run({ action: pool.released ? 'hide' : 'release', id: pool.id })">{{ pool.released ? "Make secret" : "Release" }}</button>
                        <button class="button button-ghost button-small" type="button" @click="edit(pool)">Edit</button>
                        <button class="button button-ghost button-small button-danger" type="button" @click="askDelete(pool)">Delete</button>
                    </div>

                    <div class="admin-pool-maps" v-if="opened === pool.id">
                        <form class="admin-pool-add" @submit.prevent="add(pool)">
                            <label>
                                <span class="field-label">Pick</span>
                                <input class="filter-input" type="text" v-model="pick" maxlength="10" placeholder="NM1" autocomplete="off">
                            </label>
                            <label class="admin-pool-link">
                                <span class="field-label">Beatmap link or number</span>
                                <input class="filter-input" type="text" v-model="link" autocomplete="off">
                            </label>
                            <button class="button button-small" type="submit" :disabled="busy || !pick.trim() || !link.trim()">Add</button>
                        </form>
                        <p class="muted small">NM is no mod, FM free mod and TB the tiebreaker. Mods can be combined, like HDDT1.</p>
                        <p class="form-error" v-if="problem" role="alert">{{ problem }}</p>

                        <div class="skeleton skeleton-row" v-if="!maps"></div>
                        <p class="muted" v-else-if="!maps.length">No beatmaps yet.</p>
                        <pool-maps v-else :maps="maps" v-slot="{ map }">
                            <button class="button button-ghost button-small" type="button" :disabled="busy" :aria-label="'Remove ' + map.pick"
                                @click="run({ action: 'remove', id: pool.id, pick: map.pick })">Remove</button>
                        </pool-maps>
                    </div>
                </div>

                <p class="form-error" v-if="problem && !opened" role="alert">{{ problem }}</p>
            </section>
        </template>

        <admin-action-dialog :open="!!dialog" :title="dialog ? dialog.title : ''" :text="dialog ? dialog.text || '' : ''"
            :fields="dialog ? dialog.fields : []" :confirm-label="dialog ? dialog.confirm : 'Confirm'"
            :danger="dialog ? !!dialog.danger : false" :busy="busy" :error="dialog ? problem : ''"
            @close="close" @submit="submit"></admin-action-dialog>
    </div>
</template>

<script>
    /** The map pools of tournaments: making them, filling them and releasing them. */
    app.component("admin-pools-view", {
        template: "#admin-pools-view",
        data: () => ({
            loading: true, error: "", pools: [],
            // The pool whose beatmaps are shown, and those beatmaps once they have arrived.
            opened: 0, maps: null, pick: "", link: "",
            dialog: null, busy: false, problem: ""
        }),
        methods: {
            async load() {
                try {
                    this.pools = (await this.session("GET", "/admin/api/pools")).pools || [];
                    this.error = "";
                } catch (e) {
                    this.error = e.message;
                } finally {
                    this.loading = false;
                }
            },
            async loadMaps() {
                const id = this.opened;
                if (!id) return;

                try {
                    const answer = await this.session("GET", "/admin/api/pool?id=" + id);
                    if (this.opened === id) this.maps = answer.pool.maps;
                } catch (e) {
                    if (this.opened === id) {
                        this.maps = [];
                        this.problem = e.message;
                    }
                }
            },
            toggle(pool) {
                this.opened = this.opened === pool.id ? 0 : pool.id;
                this.maps = null;
                this.pick = "";
                this.link = "";
                this.problem = "";
                this.loadMaps();
            },
            /** Sends one change and shows what it made of the pools. */
            async run(body) {
                this.busy = true;
                this.problem = "";

                try {
                    await this.session("POST", "/admin/api/pools", body);
                    await Promise.all([this.load(), this.loadMaps()]);
                    return true;
                } catch (e) {
                    this.problem = e.message;
                    return false;
                } finally {
                    this.busy = false;
                }
            },
            /** The number of a beatmap out of what somebody copied: a link to one difficulty, or just the number. */
            mapId(text) {
                const found = /^\s*(\d+)\s*$/.exec(text) || /beatmapsets\/\d+[^#]*#(?:\w*\/)?(\d+)/.exec(text)
                    || /\/(?:beatmaps|b)\/(\d+)/.exec(text);

                return found ? Number(found[1]) : 0;
            },
            async add(pool) {
                const id = this.mapId(this.link);

                if (!id) {
                    this.problem = "That link does not lead to one difficulty. Open the difficulty first and copy its link.";
                    return;
                }

                const pick = this.pick.trim().toUpperCase();

                if (await this.run({ action: "add", id: pool.id, pick: pick, map_id: id })) {
                    this.link = "";
                    // The next one is usually the next number.
                    this.pick = pick.replace(/\d+$/, number => String(Number(number) + 1));
                }
            },
            edit(pool) {
                this.problem = "";
                this.dialog = {
                    body: pool ? { action: "update", id: pool.id } : { action: "create" },
                    title: pool ? "Edit " + pool.name : "Create a map pool",
                    confirm: pool ? "Save" : "Create",
                    fields: [
                        { key: "name", label: "Name", value: pool ? pool.name : "", required: true, maxlength: 50,
                            hint: "Referees type it in the chat, for example Summer Cup finals." },
                        { key: "description", label: "Description", type: "textarea", value: pool ? pool.description : "" }
                    ]
                };
            },
            askDelete(pool) {
                this.problem = "";
                this.dialog = {
                    body: { action: "delete", id: pool.id }, title: "Delete " + pool.name, danger: true, confirm: "Delete", fields: [],
                    text: "The list of its beatmaps goes with it. This cannot be undone."
                };
            },
            async submit(values) {
                const body = Object.assign({}, this.dialog.body, values);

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
            this.setTitle("Map pools");
            this.load();
        }
    });
</script>
