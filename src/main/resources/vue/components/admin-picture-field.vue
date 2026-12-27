<template id="admin-picture-field">
    <div class="picture-field">
        <label class="field">
            <span class="field-label">{{ label }}</span>
            <input class="filter-input" type="text" inputmode="url" :value="modelValue" maxlength="300"
                placeholder="No picture" @input="$emit('update:modelValue', $event.target.value.trim())">
        </label>

        <div class="picture-field-row">
            <video v-if="isVideo" class="picture-field-preview" :src="modelValue" muted loop autoplay playsinline></video>
            <img v-else-if="modelValue" class="picture-field-preview" :src="modelValue" alt="">

            <label class="button button-ghost button-small picture-field-button" :class="{ 'is-busy': busy }">
                {{ busy ? "Uploading..." : "Upload" }}
                <input class="visually-hidden" type="file" :accept="accept" :disabled="busy" :aria-label="'Upload: ' + label" @change="upload">
            </label>
            <button v-if="modelValue" class="button button-ghost button-small" type="button" :aria-label="'Remove: ' + label"
                @click="$emit('update:modelValue', '')">Remove</button>
        </div>

        <p class="error small" v-if="error" role="alert">{{ error }}</p>
        <p class="muted small" v-if="hint">{{ hint }}</p>
    </div>
</template>

<script>
    /** The address of a picture, typed in or made by uploading a file. */
    app.component("admin-picture-field", {
        template: "#admin-picture-field",
        props: {
            modelValue: { type: String, default: "" },
            label: { type: String, required: true },
            hint: { type: String, default: "" },
            video: { type: Boolean, default: false },
            // For the games, which are not on this site and need the whole address.
            absolute: { type: Boolean, default: false }
        },
        emits: ["update:modelValue"],
        data: () => ({ busy: false, error: "" }),
        computed: {
            accept() {
                return "image/png,image/jpeg,image/webp,image/gif" + (this.video ? ",video/mp4" : "");
            },
            isVideo() {
                return /\.mp4(\?.*)?$/i.test(this.modelValue);
            }
        },
        methods: {
            async upload(event) {
                const file = event.target.files[0];
                event.target.value = "";

                if (!file) return;

                this.error = "";
                this.busy = true;

                try {
                    const answer = await this.sendFile("/admin/api/site/picture", file);

                    this.$emit("update:modelValue", (this.absolute ? window.location.origin : "") + answer.url);
                } catch (e) {
                    this.error = e.message;
                } finally {
                    this.busy = false;
                }
            }
        }
    });
</script>
