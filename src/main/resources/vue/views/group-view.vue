<template id="group-view">
    <div class="page">
        <site-nav></site-nav>

        <page-head :title="group ? group.name : 'Group'" icon="fas fa-users"
            :subtitle="group ? group.description || '' : ''" section="community"></page-head>

        <koneko-slot name="page.top"></koneko-slot>

        <nav class="segments" v-if="tabs.length > 1" aria-label="Groups">
            <a v-for="tab in tabs" :key="tab.href" :href="tab.href" :aria-current="tab.active ? 'page' : null">{{ tab.label }}</a>
        </nav>

        <section class="card">
            <load-state :loading="loading" :failed="failed === 'missing' ? '' : failed" @retry="load"
                :empty="!members.length || failed === 'missing'"
                :title="failed === 'missing' ? 'This group does not exist' : 'Nobody is in this group yet'"></load-state>

            <ul class="player-cards" v-if="!loading && !failed && members.length">
                <li v-for="member in members" :key="member.id">
                    <a class="player-card" :href="'/u/' + member.id">
                        <img :src="avatarOf(member.id)" alt="" width="56" height="56" loading="lazy">
                        <span class="player-card-text">
                            <strong>{{ member.name }}</strong>
                            <span class="muted small">
                                <country-flag :code="member.country"></country-flag>
                                seen {{ fmtRelative(member.latest_activity) }}
                            </span>
                        </span>
                    </a>
                </li>
            </ul>
        </section>

        <koneko-slot name="page.bottom"></koneko-slot>
        <site-footer></site-footer>
    </div>
</template>

<script>
    app.component("group-view", {
        template: "#group-view",
        data: () => ({ loading: true, failed: "", id: 0, group: null, members: [], groups: [] }),
        computed: {
            tabs() {
                return this.groups.map(group => ({
                    label: group.name, href: "/groups/" + group.id, active: group.id === this.id
                }));
            }
        },
        methods: {
            load() {
                return this.loadFast("group:" + this.id,
                    async () => {
                        const [one, all] = await Promise.all([
                            this.api("get_group", { id: this.id }), this.apiQuietly("get_groups")
                        ]);

                        return { group: one.group, members: one.members || [], groups: (all && all.groups) || [] };
                    },
                    body => {
                        this.group = body.group;
                        this.members = body.members;
                        this.groups = body.groups;
                        this.setTitle(body.group.name);
                    });
            }
        },
        created() {
            this.id = Number(window.location.pathname.split("/")[2]) || 0;
            this.setTitle("Group");
            this.load();
        }
    });
</script>
