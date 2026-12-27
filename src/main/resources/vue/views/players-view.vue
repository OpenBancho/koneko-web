<template id="players-view">
    <div class="page">
        <site-nav></site-nav>
        <page-head title="Players" icon="fas fa-users" section="community"></page-head>

        <section class="card">
            <h2>Find a player</h2>

            <form class="filters" @submit.prevent="submit">
                <label class="field">
                    <span class="field-label">Name</span>
                    <input class="filter-input" type="search" v-model="query" placeholder="Player name"
                        autocomplete="off">
                </label>

                <label class="field">
                    <span class="field-label">Country</span>
                    <input class="filter-input" type="text" v-model="country" maxlength="2"
                        placeholder="e.g. US" autocomplete="off">
                </label>

                <button class="button" type="submit" :disabled="loading">Search</button>
            </form>

            <load-state :loading="loading" :failed="error" :empty="searched && results.length === 0"
                @retry="runSearch" title="No players found"
                text="Try a different name or clear the country filter."></load-state>

            <table class="table rank-table" v-if="!loading && !error && results.length > 0">
                <thead>
                    <tr>
                        <th>Player</th>
                        <th class="numeric">Country</th>
                    </tr>
                </thead>
                <tbody>
                    <tr class="row-link" v-for="p in results" :key="p.id">
                        <td>
                            <span class="rank-name">
                                <country-flag :code="p.country" v-if="flagClass(p.country)"></country-flag>
                                <img class="rank-avatar" :src="avatarOf(p.id)" :alt="p.name" width="28" height="28"
                                    loading="lazy">
                                <a class="row-main" :href="'/u/' + p.id">{{ p.name }}</a>
                            </span>
                        </td>
                        <td class="numeric muted small">{{ String(p.country || "").toUpperCase() }}</td>
                    </tr>
                </tbody>
            </table>

            <page-pager :offset="offset" :limit="limit" :total="total" @go="go"></page-pager>
        </section>

        <site-footer></site-footer>
    </div>
</template>

<script>
    app.component("players-view", {
        template: "#players-view",
        data: () => ({
            query: "",
            country: "",
            results: [],
            total: 0,
            offset: 0,
            limit: 50,
            loading: false,
            searched: false,
            error: "",
            generation: 0
        }),
        methods: {
            async runSearch() {
                const gen = ++this.generation;
                const q = (this.query || "").trim();
                this.loading = true;
                this.error = "";

                try {
                    const params = { limit: this.limit, offset: this.offset };
                    if (q) params.q = q;
                    const c = (this.country || "").trim().toUpperCase();
                    if (/^[A-Z]{2}$/.test(c)) params.country = c;
                    const body = await this.playerApi("search_players", params);
                    if (gen !== this.generation) return;
                    this.results = (body && body.results) || [];
                    this.total = Number((body && body.count) || this.results.length);
                    this.searched = true;
                } catch (e) {
                    if (gen !== this.generation) return;
                    this.error = "unreachable";
                    this.results = [];
                    this.total = 0;
                } finally {
                    if (gen === this.generation) this.loading = false;
                }
            },
            go(offset) {
                this.offset = offset;
                this.keepAddress({ q: (this.query || "").trim(), country: (this.country || "").trim().toUpperCase(), offset: this.offset });
                this.runSearch();
            },
            submit() {
                this.offset = 0;
                this.keepAddress({ q: (this.query || "").trim(), country: (this.country || "").trim().toUpperCase() });
                this.runSearch();
            }
        },
        created() {
            const params = new URLSearchParams(window.location.search);
            this.query = params.get("q") || "";
            const c = (params.get("country") || "").trim().toUpperCase();
            if (/^[A-Z]{2}$/.test(c)) this.country = c;
            this.offset = Math.max(0, Number(params.get("offset")) || 0);
            this.setTitle("Players");
            this.runSearch();
        }
    });
</script>
