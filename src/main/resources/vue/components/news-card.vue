<template id="news-card">
    <article class="news-card" :class="{ 'has-picture': picture }">
        <img class="news-card-picture" v-if="picture" :src="picture" alt="" loading="lazy" referrerpolicy="no-referrer"
            @error="broken = true">
        <div class="news-card-text">
            <h2><a :href="'/news/' + encodeURIComponent(post.slug)">{{ post.title }}</a></h2>
            <p v-if="post.preview">{{ post.preview }}</p>
            <p class="muted small">{{ fmtDate(post.published_at) }} by {{ post.author }}</p>
        </div>
    </article>
</template>

<script>
    app.component("news-card", {
        template: "#news-card",
        props: { post: { type: Object, required: true } },
        // A picture that is gone would leave an empty box.
        data: () => ({ broken: false }),
        computed: {
            picture() {
                if (this.broken) return "";

                const image = String(this.post.first_image || "");

                return /^(https:\/\/|\/)/.test(image) ? image : "";
            }
        }
    });
</script>
