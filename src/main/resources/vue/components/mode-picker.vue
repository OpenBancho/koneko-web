<template id="mode-picker">
    <section class="mode-bar">
        <div class="mode-tabs" role="group" aria-label="Game mode">
            <button class="mode-tab" type="button" v-for="(label, id) in modes" :key="id"
                :class="{ active: base === id }" :aria-pressed="base === id ? 'true' : 'false'"
                @click="pickBase(id)"><mode-icon :mode="id"></mode-icon><span>{{ label }}</span></button>
        </div>

        <div class="mode-variants" role="group" aria-label="Variant" v-if="$koneko.site.specialModes">
            <button class="mode-variant" type="button" v-for="entry in variants" :key="entry.id"
                :class="{ active: variant === entry.id }" :aria-pressed="variant === entry.id ? 'true' : 'false'"
                :disabled="!allowed(base, entry.id)" @click="pick(base, entry.id)">{{ entry.label }}</button>
        </div>
    </section>
</template>

<script>
    /**
     * The two rows of buttons a ranking is picked with. The value is the mode number the server uses:
     * 0-3 plain, 4-6 relax, 8 autopilot.
     */
    app.component("mode-picker", {
        template: "#mode-picker",
        props: {
            modelValue: { type: Number, default: 0 }
        },
        emits: ["update:modelValue"],
        data: () => ({
            modes: ["osu!", "osu!taiko", "osu!catch", "osu!mania"],
            variants: [
                { id: "", label: "Vanilla" },
                { id: "relax", label: "Relax" },
                { id: "autopilot", label: "Autopilot" }
            ]
        }),
        computed: {
            base() {
                return this.modelValue === 8 ? 0 : this.modelValue % 4;
            },
            variant() {
                if (this.modelValue === 8) return "autopilot";

                return this.modelValue >= 4 ? "relax" : "";
            }
        },
        methods: {
            // Relax has no mania, autopilot is standard only.
            allowed(base, variant) {
                return !variant || (variant === "relax" ? base !== 3 : base === 0);
            },
            pickBase(base) {
                this.pick(base, this.allowed(base, this.variant) ? this.variant : "");
            },
            pick(base, variant) {
                const mode = variant === "autopilot" ? 8 : base + (variant === "relax" ? 4 : 0);

                if (mode !== this.modelValue) this.$emit("update:modelValue", mode);
            }
        }
    });
</script>
