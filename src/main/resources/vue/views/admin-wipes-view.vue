<template id="admin-wipes-view">
    <div class="admin-page">
        <header class="admin-head">
            <h1>Wipes</h1>
        </header>

        <section class="card">
            <admin-removed-scores :can="can"></admin-removed-scores>
        </section>
    </div>
</template>

<script>
    app.component("admin-wipes-view", {
        template: "#admin-wipes-view",
        props: {
            can: { type: Function, default: () => () => false }
        },
        created() {
            this.setTitle("Wipes");
        }
    });
</script>
