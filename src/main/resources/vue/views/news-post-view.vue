<template id="news-post-view">
    <div class="page">
        <site-nav></site-nav>
        <page-head title="News" icon="fas fa-newspaper" section="community"><a class="button button-ghost button-small" href="/news">All news</a></page-head>

        <koneko-slot name="page.top"></koneko-slot>

        <section class="card" v-if="loading || failed">
            <load-state :loading="loading" :failed="failed === 'missing' ? '' : failed" empty :rows="4" @retry="load"
                title="This post does not exist" text="It may have been removed, or the address is wrong."></load-state>
        </section>

        <template v-else-if="post">
            <article class="card article">
                <img class="article-picture" v-if="picture" :src="picture" alt="" referrerpolicy="no-referrer"
                    @error="broken = true">
                <h1>{{ post.title }}</h1>
                <p class="muted">{{ fmtDate(post.published_at) }} by {{ post.author }}</p>

                <!-- Rendered from Markdown on the server, which escapes everything that is not Markdown. -->
                <div class="doc-body" v-html="post.html"></div>
            </article>

            <nav class="article-nav" v-if="older || newer" aria-label="Other posts">
                <a v-if="older" :href="'/news/' + encodeURIComponent(older.slug)"><span class="muted small">Older</span>{{ older.title }}</a>
                <a v-if="newer" class="is-newer" :href="'/news/' + encodeURIComponent(newer.slug)"><span class="muted small">Newer</span>{{ newer.title }}</a>
            </nav>

            <comment-list type="news_post" :target="post.id"></comment-list>
        </template>

        <koneko-slot name="page.bottom"></koneko-slot>
        <site-footer></site-footer>
    </div>
</template>

<script>
    app.component("news-post-view", {
        template: "#news-post-view",
        data: () => ({ loading: true, failed: "", post: null, broken: false }),
        computed: {
            picture() {
                if (this.broken) return "";

                const image = String((this.post && this.post.first_image) || "");

                return /^(https:\/\/|\/)/.test(image) ? image : "";
            },
            newer() {
                return this.neighbour("newer");
            },
            older() {
                return this.neighbour("older");
            }
        },
        methods: {
            neighbour(name) {
                const entry = this.post && this.post.navigation && this.post.navigation[name];

                return entry && entry.slug ? entry : null;
            },
            load() {
                const slug = window.location.pathname.split("/")[2];

                return this.loadFast("news:" + slug, () => this.session("GET", "/data/lazer/news/" + slug), body => {
                    this.post = body;
                    this.setTitle(body.title);
                });
            }
        },
        created() {
            this.setTitle("News");
            this.load();
        }
    });
</script>
