<template id="grade-badge">
    <span class="grade-badge" :class="'grade-' + key" :title="title" role="img" :aria-label="title"><span>{{ letters }}</span></span>
</template>

<script>
    /** The grade of a play as a badge. XH and SH are the silver ones, set with Hidden or Flashlight. */
    app.component("grade-badge", {
        template: "#grade-badge",
        props: { grade: { type: String, default: "F" } },
        computed: {
            key() {
                const grade = String(this.grade || "F").toLowerCase().replace("+", "h");

                return { ss: "x", ssh: "xh" }[grade] || grade;
            },
            letters() {
                return { x: "SS", xh: "SS", sh: "S" }[this.key] || this.key.toUpperCase();
            },
            title() {
                return "Grade " + this.letters + (this.key.length === 2 && this.key.endsWith("h") ? " (silver)" : "");
            }
        }
    });
</script>
