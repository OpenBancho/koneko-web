<template id="news-view">
    <div class="page">
        <site-nav></site-nav>
        <page-head title="News" icon="fas fa-newspaper" section="community" :filters="filters"></page-head>

        <koneko-slot name="page.top"></koneko-slot>

        <section class="card" v-if="loading || failed || !posts.length">
            <load-state :loading="loading" :failed="failed" :empty="!posts.length" :rows="4" @retry="load"
                title="No news yet" text="Announcements from the staff will appear here and in the lazer client."></load-state>
        </section>

        <section class="news-list" v-else>
            <news-card v-for="post in posts" :key="post.id" :post="post"></news-card>
        </section>

        <page-pager :offset="(page - 1) * limit" :limit="limit" :total="total" @go="go"></page-pager>

        <koneko-slot name="page.bottom"></koneko-slot>
        <site-footer></site-footer>
    </div>
</template>

<script>
    app.component("news-view", {
        template: "#news-view",
        data: () => ({ loading: true, failed: "", posts: [], years: [], year: 0, page: 1, limit: 12, total: 0 }),
        computed: {
            filters() {
                if (this.years.length < 2) return [];

                return [{ label: "Latest", href: "/news", active: !this.year }].concat(this.years.map(year => ({
                    label: String(year), href: "/news?year=" + year, active: this.year === year
                })));
            }
        },
        methods: {
            go(offset) {
                this.page = Math.floor(offset / this.limit) + 1;
                this.load();
            },
            load() {
                this.keepAddress({ year: this.year, page: this.page > 1 ? this.page : "" });

                const query = "?limit=" + this.limit + "&page=" + this.page + (this.year ? "&year=" + this.year : "");

                return this.loadFast("news" + query, () => this.session("GET", "/data/lazer/news" + query), body => {
                    this.posts = body.news_posts || [];
                    this.years = (body.news_sidebar && body.news_sidebar.years) || [];
                    this.total = Number(body.total || this.posts.length);
                });
            }
        },
        created() {
            const query = new URLSearchParams(window.location.search);

            this.setTitle("News");
            this.year = Number(query.get("year")) || 0;
            this.page = Math.max(1, Number(query.get("page")) || 1);
            this.load();
        }
    });
</script>
