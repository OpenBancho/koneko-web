<template id="news-card">
    <article class="news-card row-link" :class="{ 'has-picture': picture }">
        <div class="news-card-picture">
            <img v-if="picture" :src="picture" alt="" loading="lazy" referrerpolicy="no-referrer" @error="broken = true">
            <time class="news-card-date" :datetime="post.published_at" :title="fmtDate(post.published_at)"><b>{{ day }}</b>{{ month }}</time>
        </div>
        <div class="news-card-text">
            <h2><a class="row-main" :href="'/news/' + encodeURIComponent(post.slug)">{{ post.title }}</a></h2>
            <p v-if="post.preview">{{ post.preview }}</p>
            <p class="muted small">by {{ post.author }}</p>
        </div>
    </article>
</template>

<script>
    app.component("news-card", {
        template: "#news-card",
        props: { post: { type: Object, required: true } },
        // A picture that is gone leaves the pattern of the section.
        data: () => ({ broken: false }),
        computed: {
            day() {
                return new Date(this.post.published_at).getDate() || "";
            },
            month() {
                const date = new Date(this.post.published_at);

                return isNaN(date) ? "" : date.toLocaleDateString("en", { month: "short", year: "numeric" });
            },
            picture() {
                if (this.broken) return "";

                const image = String(this.post.first_image || "");

                return /^(https:\/\/|\/)/.test(image) ? image : "";
            }
        }
    });
</script>
