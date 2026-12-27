<template id="admin-logs-view">
    <div class="admin-page">
        <header class="admin-head">
            <h1>Logs</h1>
            <p class="muted">What staff did and what players reported. Click an entry to read all of it.</p>
        </header>

        <section class="card">
            <admin-log-list></admin-log-list>
        </section>
    </div>
</template>

<script>
    app.component("admin-logs-view", {
        template: "#admin-logs-view",
        created() {
            this.setTitle("Logs");
        }
    });
</script>
