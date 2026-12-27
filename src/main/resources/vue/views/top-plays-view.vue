<template id="top-plays-view">
    <div class="page">
        <site-nav></site-nav>
        <ranking-head active="top-plays" :mode="mode"></ranking-head>

        <koneko-slot name="leaderboard.top"></koneko-slot>
        <koneko-slot name="page.top"></koneko-slot>

        <mode-picker :model-value="mode" @update:model-value="pickMode"></mode-picker>

        <section class="card">
            <load-state :loading="loading" :failed="failed" :empty="!rows.length" @retry="load"
                title="No ranked play in this mode yet"
                text="The plays worth the most pp on the whole server are listed here."></load-state>

            <ol class="play-list" v-if="!loading && !failed && rows.length" :start="offset + 1">
                <li class="play-row row-link" v-for="(score, index) in rows" :key="score.id">
                    <span class="play-place">#{{ fmtNumber(offset + index + 1) }}</span>

                    <span class="play-cover" :style="cover(score)" aria-hidden="true"></span>

                    <span class="play-grade" :class="'grade-' + gradeOf(score)">{{ score.grade }}</span>

                    <span class="play-main">
                        <a class="play-title row-main" :href="'/scores/' + score.id">
                            <template v-if="score.beatmap">{{ score.beatmap.title }}
                                <span class="muted">by {{ score.beatmap.artist }}</span></template>
                            <template v-else>Unknown beatmap</template>
                        </a>
                        <span class="play-sub">
                            <template v-if="score.player">
                                <country-flag :code="score.player.country"></country-flag>
                                <a :href="'/u/' + score.player.id + (mode ? '?mode=' + mode : '')">{{ score.player.name }}</a>
                                <clan-tag :clan="score.player.clan"></clan-tag>
                            </template>
                            <span class="muted" v-if="score.beatmap">{{ score.beatmap.version }}</span>
                            <span class="muted">{{ fmtRelative(score.play_time) }}</span>
                        </span>
                    </span>

                    <span class="play-mods">{{ fmtMods(score.mods, score.lazer_score).join(" ") }}</span>
                    <span class="play-acc">{{ fmtAccuracy(score.acc) }}</span>
                    <span class="play-pp">{{ fmtNumber(Math.round(score.pp)) }}<span class="unit">pp</span></span>
                </li>
            </ol>

            <page-pager :offset="offset" :limit="limit" :total="total" @go="go"></page-pager>
        </section>

        <koneko-slot name="page.bottom"></koneko-slot>
        <koneko-slot name="leaderboard.bottom"></koneko-slot>
        <site-footer></site-footer>
    </div>
</template>

<script>
    app.component("top-plays-view", {
        template: "#top-plays-view",
        data: () => ({ loading: true, failed: "", rows: [], total: 0, offset: 0, limit: 50, mode: 0 }),
        methods: {
            cover(score) {
                const set = score.beatmap && score.beatmap.set_id;

                return set ? { backgroundImage: 'url("' + this.coverUrl(set, "list") + '")' } : null;
            },
            gradeOf(score) {
                return String(score.grade || "f").toLowerCase().replace("+", "plus");
            },
            pickMode(mode) {
                this.mode = mode;
                this.go(0);
            },
            go(offset) {
                this.offset = offset;
                this.load();
            },
            load() {
                this.keepAddress({ mode: this.mode, offset: this.offset });

                return this.loadFast("topPlays:" + this.mode + ":" + this.offset,
                    () => this.api("get_top_scores", { mode: this.mode, offset: this.offset, limit: this.limit }),
                    body => {
                        this.rows = body.results || [];
                        this.total = Number(body.count || 0);
                    });
            }
        },
        created() {
            this.setTitle("Top plays");
            this.mode = this.modeFromAddress();
            this.offset = Math.max(0, Number(new URLSearchParams(window.location.search).get("offset")) || 0);
            this.load();
        }
    });
</script>
