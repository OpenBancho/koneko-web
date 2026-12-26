<template id="picture-viewer">
    <dialog class="picture-viewer" ref="dialog" :aria-label="title" @close.stop="$emit('close')" @click.self="close"
        @keydown.left.prevent="move(-1)" @keydown.right.prevent="move(1)">
        <img :src="images[index]" :alt="title + caption" @click="close">

        <div class="picture-viewer-bar">
            <button class="button button-small" type="button" v-if="images.length > 1" aria-label="Previous picture"
                @click="move(-1)">&larr;</button>
            <span class="picture-viewer-title" aria-live="polite">{{ title }}{{ caption }}</span>
            <button class="button button-small" type="button" v-if="images.length > 1" aria-label="Next picture"
                @click="move(1)">&rarr;</button>
            <button class="button button-small" type="button" @click="close">Close</button>
        </div>
    </dialog>
</template>

<script>
    /** Pictures as large as the window allows. Arrow keys go through them, Escape or a click closes it. */
    app.component("picture-viewer", {
        template: "#picture-viewer",
        props: {
            images: { type: Array, required: true },
            start: { type: Number, default: 0 },
            title: { type: String, default: "" }
        },
        emits: ["close"],
        data() {
            return { index: this.start };
        },
        computed: {
            caption() {
                return this.images.length > 1 ? ", picture " + (this.index + 1) + " of " + this.images.length : "";
            }
        },
        methods: {
            move(by) {
                this.index = (this.index + by + this.images.length) % this.images.length;
            },
            close() {
                this.$refs.dialog.close();
            }
        },
        mounted() {
            this.$refs.dialog.showModal();
        }
    });
</script>
