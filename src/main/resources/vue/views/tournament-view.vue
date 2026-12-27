<template id="tournament-view">
    <div class="page">
        <site-nav></site-nav>
        <page-head :title="pool ? pool.name : 'Map pool'" icon="fas fa-trophy" section="beatmaps" :subtitle="pool ? pool.description : ''">
            <a class="button button-ghost button-small" href="/tournaments">All map pools</a>
        </page-head>

        <koneko-slot name="page.top"></koneko-slot>

        <section class="card">
            <load-state :loading="loading" :failed="failed === 'missing' ? '' : failed" :empty="!maps.length || !!failed" @retry="load"
                :title="failed === 'missing' ? 'This map pool does not exist' : 'This map pool is empty'"></load-state>

            <template v-if="!loading && !failed">
                <template v-for="group in groups" :key="group.name">
                    <h2 class="pool-group">{{ group.label }}</h2>
                    <pool-maps :maps="group.maps"></pool-maps>
                </template>
            </template>
        </section>

        <koneko-slot name="page.bottom"></koneko-slot>
        <site-footer></site-footer>
    </div>
</template>

<script>
    app.component("tournament-view", {
        template: "#tournament-view",
        data: () => ({ loading: true, failed: "", pool: null }),
        computed: {
            maps() {
                return (this.pool && this.pool.maps) || [];
            },
            // They arrive in the order they are played, so one group follows the other.
            groups() {
                const labels = {
                    NM: "No mod", HD: "Hidden", HR: "Hard Rock", DT: "Double Time", NC: "Nightcore", HDHR: "Hidden and Hard Rock",
                    HDDT: "Hidden and Double Time", EZ: "Easy", FL: "Flashlight", FM: "Free mod", TB: "Tiebreaker"
                };
                const groups = [];

                this.maps.forEach(map => {
                    const last = groups[groups.length - 1];

                    if (last && last.name === map.group) last.maps.push(map);
                    else groups.push({ name: map.group, label: labels[map.group] || map.group, maps: [map] });
                });

                return groups;
            }
        },
        methods: {
            load() {
                const id = Number(window.location.pathname.split("/")[2]) || 0;

                return this.loadFast("pool:" + id, () => this.api("tournaments/pool", { id: id }), body => {
                    this.pool = body.pool;
                    this.setTitle(body.pool.name);
                });
            }
        },
        created() {
            this.setTitle("Map pool");
            this.load();
        }
    });
</script>
