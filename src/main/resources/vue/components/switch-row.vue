<template id="switch-row">
    <label class="switch-row">
        <span class="switch-row-text">
            <span class="switch-row-label">{{ label }}</span>
            <span class="muted small" v-if="hint">{{ hint }}</span>
        </span>
        <input class="switch" type="checkbox" role="switch" :checked="modelValue"
            @change="$emit('update:modelValue', $event.target.checked)">
    </label>
</template>

<script>
    /** A setting that is on or off, with a line that says what that means. */
    app.component("switch-row", {
        template: "#switch-row",
        props: {
            modelValue: { type: Boolean, default: false },
            label: { type: String, required: true },
            hint: { type: String, default: "" }
        },
        emits: ["update:modelValue"]
    });
</script>
