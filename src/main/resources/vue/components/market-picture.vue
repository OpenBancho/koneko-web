<template id="market-picture">
    <img class="market-picture" v-if="src && !broken" :src="src" :alt="alt" loading="lazy" @error="broken = true">

    <span class="market-picture market-picture-none" v-else :style="look" role="img" :aria-label="alt">
        <span class="market-picture-panel" v-if="colours">
            <span class="market-picture-line"></span>
            <span class="market-picture-button"></span>
        </span>
        <span class="market-picture-letter" v-else>{{ name.charAt(0).toUpperCase() }}</span>
    </span>
</template>

<script>
    /**
     * The picture of a plugin or theme. Without one, a theme shows its own colours and a plugin its first letter.
     */
    app.component("market-picture", {
        template: "#market-picture",
        props: {
            src: { type: String, default: null },
            name: { type: String, default: "" },
            alt: { type: String, default: "" },
            /** The css_variables of a theme. */
            colours: { type: Object, default: null }
        },
        data: () => ({ broken: false }),
        watch: {
            src() {
                this.broken = false;
            }
        },
        computed: {
            look() {
                if (!this.colours) return null;

                return {
                    "--picture-page": this.colours["--page-bg"],
                    "--picture-panel": this.colours["--panel"],
                    "--picture-text": this.colours["--text"],
                    "--picture-accent": this.colours["--accent"]
                };
            }
        }
    });
</script>
