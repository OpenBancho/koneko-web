<template id="players-view">
    <div class="page">
        <site-nav></site-nav>
        <page-head title="Players" icon="fas fa-users" section="community"></page-head>

        <section class="card">
            <h2>Find a player</h2>

            <form class="search-form" @submit.prevent="submit" style="display:flex;gap:8px;margin-bottom:16px;">
                <input
                    class="input"
                    type="search"
                    v-model="query"
                    placeholder="Player name"
                    autocomplete="off"
                    style="flex:1;"
                >
                <button class="button" type="submit" :disabled="loading">Search</button>
            </form>

            <p class="error" v-if="error">{{ error }}</p>
            <p class="muted" v-else-if="loading">Searching&hellip;</p>
            <p class="muted" v-else-if="searched && results.length === 0">No players found.</p>

            <div class="list" v-if="results.length > 0">
                <a
                    class="list-row"
                    v-for="p in results"
                    :key="p.id"
                    :href="'/u/' + p.id"
                    style="display:flex;align-items:center;gap:12px;padding:8px 4px;text-decoration:none;color:inherit;"
                >
                    <img
                        :src="'https://a.' + domain + '/' + p.id"
                        :alt="p.name"
                        width="32"
                        height="32"
                        style="border-radius:6px;object-fit:cover;"
                    >
                    <span>{{ p.name }}</span>
                    <span class="muted small" style="margin-left:auto;text-transform:uppercase;">{{ p.country }}</span>
                </a>
            </div>
        </section>

        <site-footer></site-footer>
    </div>
</template>

<script>
    app.component("players-view", {
        template: "#players-view",
        data: () => ({
            query: "",
            results: [],
            loading: false,
            searched: false,
            error: "",
            generation: 0
        }),
        computed: {
            domain() {
                return this.$koneko.domain;
            }
        },
        methods: {
            async runSearch() {
                const gen = ++this.generation;
                const q = (this.query || "").trim();
                this.loading = true;
                this.error = "";

                try {
                    const params = { limit: 50 };
                    if (q) params.q = q;
                    const body = await this.api("search_players", params);
                    if (gen !== this.generation) return;
                    this.results = (body && body.results) || [];
                    this.searched = true;
                } catch (e) {
                    if (gen !== this.generation) return;
                    this.error = "Could not load players.";
                    this.results = [];
                } finally {
                    if (gen === this.generation) this.loading = false;
                }
            },
            submit() {
                const q = (this.query || "").trim();
                const target = q ? "/players?q=" + encodeURIComponent(q) : "/players";
                window.history.replaceState({}, "", target);
                this.runSearch();
            }
        },
        created() {
            this.query = new URLSearchParams(window.location.search).get("q") || "";
            this.setTitle("Players");
            this.runSearch();
        }
    });
</script>
