<template id="home-view">
    <div class="page">
        <site-nav></site-nav>

        <koneko-slot name="home.top"></koneko-slot>
        <koneko-slot name="page.top"></koneko-slot>

        <div class="announcement" v-if="home.announcement">
            <span class="announcement-icon" aria-hidden="true">i</span>
            <span>{{ home.announcement }}</span>
            <a v-if="home.announcementLink" :href="home.announcementLink"
               target="_blank" rel="noopener">here!</a>
        </div>

        <section class="hero-band" :class="{ 'has-video-bg': isHeroVideo }" :style="heroStyle">
            <video v-if="isHeroVideo" class="hero-video-bg" autoplay loop muted playsinline>
                <source :src="heroVideoSrc" type="video/mp4">
            </video>
            <div class="hero-inner">
                <div class="hero-logo" :class="{ 'is-wide': home.logoImage && home.logoOnly }">
                    <img v-if="home.logoImage" :src="home.logoImage" :alt="site.name">
                    <span v-else>{{ initials }}</span>
                </div>

                <h1 class="hero-title">Play osu! on {{ site.name }}</h1>
                <p class="hero-tagline" v-if="site.tagline">{{ site.tagline }}</p>
                <p class="hero-tagline" v-else>Your own ranking, your own beatmaps, your own scores.</p>

                <div class="hero-actions">
                    <a class="button" v-if="!user" href="/login">Log in and play</a>
                    <a class="button" v-else :href="'/u/' + user.id">My profile</a>

                    <a class="button button-ghost" v-if="!linkHidden('/connect')" href="/connect">How to connect</a>
                </div>
            </div>
        </section>

        <section class="stat-strip" v-if="home.showStats">
            <div class="stat-strip-item">
                <span class="stat-strip-value">{{ fmtNumber(stat('players')) }}</span>
                <span class="stat-strip-label">Registered players</span>
            </div>
            <div class="stat-strip-item">
                <span class="stat-strip-value">{{ fmtNumber(stat('online')) }}</span>
                <span class="stat-strip-label">Online now</span>
            </div>
            <div class="stat-strip-item">
                <span class="stat-strip-value">{{ fmtNumber(stat('beatmaps')) }}</span>
                <span class="stat-strip-label">Beatmaps</span>
            </div>
            <div class="stat-strip-item">
                <span class="stat-strip-value">{{ fmtNumber(stat('scores')) }}</span>
                <span class="stat-strip-label">Total scores</span>
            </div>
        </section>

        <!-- One row under the other. The cards of a row are as tall as the tallest of them, so no column ends early,
             however much or little a server has to show. -->
        <div class="home-grid">
            <section v-if="news.length">
                <div class="card-head">
                    <h2>News</h2>
                    <a class="card-more" href="/news">All news</a>
                </div>

                <div class="home-news">
                    <news-card v-for="post in news" :key="post.id" :post="post"></news-card>
                </div>
            </section>

            <!-- Wide cards take two thirds of a row, narrow ones share the rest, and whatever is left in a row is filled.
                 Each panel can be turned off in config.yml or stays away while it has nothing to show, and each one
                 fails on its own, so a missing list never takes the front page down with it. -->
            <div class="home-row">
                <!-- The best osu!standard score of the server, as a looping video rendered by bancho.jar.
                     The bar on top names the play; the clip itself ends on the results screen. While
                     bancho.jar is still drawing it the bar is shown over a placeholder, and without any
                     score at all the panel is not shown. -->

                <section class="card home-wide best-replay" v-if="home.showBestReplay && bestReplay && bestReplay.score">
                    <div class="best-replay-bar">
                        <span class="best-replay-label">Best play</span>

                        <a class="best-replay-player" v-if="bestReplay.player"
                           :href="'/u/' + bestReplay.player.id">{{ bestReplay.player.name }}</a>

                        <a class="best-replay-map" v-if="bestReplay.beatmap"
                           :href="'/beatmapsets/' + bestReplay.beatmap.set_id">
                            {{ bestReplay.beatmap.artist }} - {{ bestReplay.beatmap.title }}
                        </a>

                        <span class="best-replay-chip" v-if="bestReplay.beatmap" title="Difficulty">
                            {{ bestReplay.beatmap.version }}
                        </span>
                        <span class="best-replay-chip" v-if="bestReplay.beatmap" title="Star rating">
                            &#9733; {{ fmtDecimal(bestReplay.beatmap.diff, 2) }}
                        </span>
                        <span class="best-replay-chip" v-if="replayMods.length" title="Mods">
                            {{ replayMods.join(", ") }}
                        </span>

                        <a class="best-replay-pp" :href="'/scores/' + bestReplay.score.id">
                            {{ fmtDecimal(bestReplay.score.pp, 0) }}<span class="unit">pp</span>
                        </a>
                    </div>

                    <div class="best-replay-stage">
                        <video v-if="bestReplay.status === 'ready' && bestReplay.video_url"
                               ref="replayVideo" class="best-replay-video"
                               :src="bestReplay.video_url" autoplay loop muted playsinline preload="auto"></video>

                        <div class="best-replay-pending" v-else :style="replayCover" role="status">
                            <span class="best-replay-spinner" aria-hidden="true"></span>
                            <span>The video of this play is being made. That takes a few minutes, but only once.</span>
                        </div>

                        <button type="button" class="best-replay-sound" v-if="bestReplay.status === 'ready'"
                                @click="toggleReplaySound"
                                :aria-label="replayMuted ? 'Turn the sound on' : 'Turn the sound off'">
                            {{ replayMuted ? "Sound off" : "Sound on" }}
                        </button>
                    </div>
                </section>

                <div class="home-side" v-if="daily || topPlayers.length">
                    <a class="card home-daily" v-if="daily" href="/leaderboard/daily">
                        <span class="home-daily-title">Today's daily challenge</span>
                        <span class="muted">{{ fmtNumber(daily.players) }} {{ daily.players === 1 ? "player has" : "players have" }} set a score so far</span>
                    </a>

                    <section class="card" v-if="topPlayers.length">
                        <div class="card-head">
                            <h2>Top players</h2>
                            <a class="card-more" :href="'/leaderboard' + modeSuffix">Ranking</a>
                        </div>

                        <ol class="mini-ranking">
                            <li class="row-link" v-for="player in topPlayers" :key="player.id">
                                <span class="mini-rank">{{ player.rank }}</span>
                                <country-flag :code="player.country"></country-flag>
                                <a class="row-main" :href="'/u/' + player.id + modeSuffix">{{ player.name }}</a>
                                <span class="mini-value">{{ fmtNumber(player.pp) }}<span class="unit">pp</span></span>
                            </li>
                        </ol>
                    </section>
                </div>

                <div class="card home-wide home-scores" v-if="home.showTopScores">
                    <div class="card-head">
                        <h2>Best scores</h2>
                        <a class="card-more" href="/leaderboard/top-plays">All top plays</a>
                    </div>

                    <p class="muted" v-if="loading && !topScores.length">Loading...</p>
                    <p class="muted" v-else-if="!topScores.length">No score has been set yet.</p>

                    <ul class="home-list" v-else>
                        <li class="home-list-row row-link" v-for="(score, index) in topScores"
                            :key="score.id || index">
                            <span class="home-list-rank">{{ index + 1 }}</span>

                            <div class="home-list-main">
                                <a class="home-list-name row-main" v-if="score.beatmap"
                                    :href="'/scores/' + score.id">
                                    {{ score.beatmap.artist }} - {{ score.beatmap.title }}
                                    <span class="muted" v-if="score.beatmap.version">[{{ score.beatmap.version }}]</span>
                                </a>
                                <a class="home-list-name row-main" v-else :href="'/scores/' + score.id">Unknown beatmap</a>

                                <span class="home-list-sub">
                                    <a v-if="score.player" :href="'/u/' + score.player.id">{{ score.player.name }}</a>
                                    <span v-else>Unknown player</span>
                                    &middot; {{ fmtAccuracy(score.acc) }}
                                    <span v-if="scoreMods(score).length">&middot; {{ scoreMods(score).join(", ") }}</span>
                                </span>
                            </div>

                            <span class="home-list-pp">{{ fmtDecimal(score.pp, 0) }}<span class="unit">pp</span></span>
                        </li>
                    </ul>
                </div>

                <div class="card" v-if="home.showNewPlayers">
                    <div class="card-head">
                        <h2>New players</h2>
                    </div>

                    <p class="muted" v-if="loading && !newPlayers.length">Loading...</p>
                    <p class="muted" v-else-if="!newPlayers.length">Nobody has registered yet.</p>

                    <ul class="home-list" v-else>
                        <li class="home-list-row row-link" v-for="player in newPlayers" :key="player.id">
                            <img class="home-list-avatar" :src="avatarUrl(player.id)" :alt="player.name">

                            <div class="home-list-main">
                                <a class="home-list-name row-main" :href="'/u/' + player.id">
                                    <span class="country-tag" v-if="flagClass(player.country)"
                                        :class="flagClass(player.country)"
                                        :title="player.country.toUpperCase()"></span>
                                    {{ player.name }}
                                </a>
                                <span class="home-list-sub">joined {{ fmtRelative(player.creation_time) }}</span>
                            </div>
                        </li>
                    </ul>
                </div>

                <section class="card" v-if="topCountries.length">
                    <div class="card-head">
                        <h2>Top countries</h2>
                        <a class="card-more" :href="'/leaderboard/countries' + modeSuffix">Ranking</a>
                    </div>

                    <ol class="mini-ranking">
                        <li class="row-link" v-for="row in topCountries" :key="row.country">
                            <span class="mini-rank">{{ row.rank }}</span>
                            <country-flag :code="row.country"></country-flag>
                            <a class="row-main" :href="'/leaderboard?country=' + row.country + (home.leaderboardMode ? '&mode=' + home.leaderboardMode : '')">{{ countryName(row.country) }}</a>
                            <span class="mini-value">{{ fmtNumber(row.pp) }}<span class="unit">pp</span></span>
                        </li>
                    </ol>
                </section>

                <section class="card" v-if="topClans.length">
                    <div class="card-head">
                        <h2>Top clans</h2>
                        <a class="card-more" :href="'/leaderboard/clans' + modeSuffix">Ranking</a>
                    </div>

                    <ol class="mini-ranking">
                        <li class="row-link" v-for="clan in topClans" :key="clan.id">
                            <span class="mini-rank">{{ clan.rank }}</span>
                            <span class="clan-tag">{{ clan.tag }}</span>
                            <a class="row-main" :href="'/clans/' + clan.id + modeSuffix">{{ clan.name }}</a>
                            <span class="mini-value">{{ fmtNumber(clan.pp) }}<span class="unit">pp</span></span>
                        </li>
                    </ol>
                </section>
            </div>

            <section class="card" v-if="site.description">
                <h2>About {{ site.name }}</h2>
                <p class="hero-description">{{ site.description }}</p>
            </section>
        </div>

        <koneko-slot name="page.bottom"></koneko-slot>
        <koneko-slot name="home.bottom"></koneko-slot>

        <site-footer></site-footer>
    </div>
</template>

<script>
    app.component("home-view", {
        template: "#home-view",
        data: () => ({
            loading: true,
            stats: null,
            newPlayers: [],
            topScores: [],
            topPlayers: [],
            topCountries: [],
            topClans: [],
            news: [],
            daily: null,
            bestReplay: null,
            replayMuted: true,
            replayTimer: null
        }),
        computed: {
            site() {
                return this.$koneko.site || {};
            },
            home() {
                return this.site.home || {};
            },
            modeSuffix() {
                return this.home.leaderboardMode ? "?mode=" + this.home.leaderboardMode : "";
            },
            links() {
                return this.site.links || {};
            },
            user() {
                return this.$koneko.user;
            },
            domain() {
                return this.$koneko.domain;
            },
            initials() {
                const name = String(this.site.name || "").trim();

                if (!name) return "?";

                return name.split(/\s+/).slice(0, 2)
                    .map(word => word.charAt(0).toUpperCase()).join("");
            },
            // The score lists tag every stable score "CL"; on the bar only real mods are worth a chip.
            replayMods() {
                return this.bestReplay && this.bestReplay.score
                    ? this.scoreMods(this.bestReplay.score).filter(mod => mod !== "CL")
                    : [];
            },
            replayCover() {
                const beatmap = this.bestReplay && this.bestReplay.beatmap;

                return beatmap ? { backgroundImage: 'url("' + this.coverUrl(beatmap.set_id, "cover") + '")' } : null;
            },
            isHeroVideo() {
                const src = this.home.heroVideo || this.home.heroImage;
                if (!src) return false;
                return /\.mp4(\?.*)?$/i.test(src) || src === '/logo.mp4';
            },
            heroVideoSrc() {
                return this.home.heroVideo || this.home.heroImage || '/logo.mp4';
            },
            // The band keeps its gradient when no image is configured, so the
            // front page looks finished out of the box.
            heroStyle() {
                if (this.isHeroVideo) return {};
                const image = this.home.heroImage;

                return image ? { backgroundImage: "url('" + image + "')" } : {};
            }
        },
        methods: {
            stat(name) {
                return this.stats ? this.stats[name] : null;
            },
            // Avatars come from the avatar host of this server, not from the
            // site itself, so the domain of the deployment decides the address.
            avatarUrl(id) {
                return this.avatarOf(id);
            },
            scoreMods(score) {
                return this.fmtMods(score.mods, score.lazer_score);
            },
            // Both panels answer with the standard paginated envelope.
            rowsOf(body) {
                return (body && body.results) || [];
            },
            // The API has spelled its counters more than one way, so the names
            // the strip uses are resolved here. DataRoutes used to do this.
            counters(stats) {
                if (!stats) return null;

                const pick = (...names) => {
                    for (const name of names) {
                        if (typeof stats[name] === "number") return stats[name];
                    }

                    return null;
                };

                return {
                    online: pick("onlinePlayers", "online_players", "online"),
                    players: pick("totalPlayers", "total_players", "players"),
                    beatmaps: pick("maps", "beatmaps", "totalMaps"),
                    scores: pick("scores", "totalScores")
                };
            },
            toggleReplaySound() {
                const video = this.$refs.replayVideo;

                if (!video) return;

                this.replayMuted = !this.replayMuted;
                video.muted = this.replayMuted;

                // A play started with the sound off may be paused by the browser; the click allows it.
                if (!this.replayMuted) video.play().catch(() => {});
            },
            // The clip is rendered on the server the first time somebody asks, so a "rendering"
            // answer is asked again every few seconds until it is ready. A page that is left
            // stops asking.
            async loadBestReplay() {
                try {
                    const response = await fetch("/best-replay", { headers: { Accept: "application/json" } });

                    if (!response.ok) throw new Error("status " + response.status);

                    this.bestReplay = await response.json();
                } catch (e) {
                    // the panel simply stays as it is; the next round asks again
                }

                const status = this.bestReplay && this.bestReplay.status;

                if (status === "rendering" && !this.unmounted) {
                    this.replayTimer = setTimeout(() => this.loadBestReplay(), 5000);
                }
            },
            apply(body) {
                this.stats = body.stats || null;
                this.newPlayers = body.newPlayers || [];
                this.topScores = body.topScores || [];
                this.topPlayers = body.topPlayers || [];
                this.topCountries = body.topCountries || [];
                this.topClans = body.topClans || [];
                this.news = body.news || [];
                this.daily = body.daily || null;
            }
        },
        beforeUnmount() {
            this.unmounted = true;
            clearTimeout(this.replayTimer);
        },
        async created() {
            this.setTitle(null);

            if (this.home.showBestReplay) {
                // not awaited: the video must never hold the rest of the page back
                this.loadBestReplay();
            }

            // FastLoad: paint the numbers of the last visit right away, so
            // the page is never empty while the API answer is on its way.
            const cached = this.fastLoad("home");

            if (cached) {
                this.apply(cached);
                this.loading = false;
            }

            try {
                // The counters come from the API on this origin, so the front
                // page is no longer proxied through /data/home.
                // The three of them are independent, so they are asked for at
                // once instead of one after the other. The panels use the
                // quiet call: a panel that fails greys out, the page does not.
                const ranking = { mode: this.home.leaderboardMode, limit: this.home.leaderboardSize || 5 };
                const show = this.home.showLeaderboard;
                const lazer = this.$koneko.lazerEnabled;

                const [stats, players, scores, best, countries, clans, news, days] = await Promise.all([
                    this.home.showStats
                        ? this.api("get_server_stats")
                        : Promise.resolve(null),
                    this.home.showNewPlayers
                        ? this.apiQuietly("get_recent_players",
                            { limit: this.home.newPlayersSize || 5 })
                        : Promise.resolve(null),
                    this.home.showTopScores
                        ? this.apiQuietly("get_top_scores",
                            { limit: this.home.topScoresSize || 5 })
                        : Promise.resolve(null),
                    show ? this.apiQuietly("get_leaderboard", ranking) : null,
                    show ? this.apiQuietly("get_country_leaderboard", ranking) : null,
                    show ? this.apiQuietly("get_clan_leaderboard", ranking) : null,
                    lazer ? this.session("GET", "/data/lazer/news?limit=3").catch(() => null) : null,
                    lazer ? this.session("GET", "/data/lazer/daily?limit=1").catch(() => null) : null
                ]);
                const day = (days || [])[0];

                const body = {
                    stats: this.home.showStats ? this.counters(stats) : null,
                    newPlayers: this.rowsOf(players),
                    topScores: this.rowsOf(scores),
                    topPlayers: this.rowsOf(best),
                    topCountries: this.rowsOf(countries),
                    topClans: this.rowsOf(clans).filter(clan => clan.pp > 0),
                    news: (news && news.news_posts) || [],
                    // The list is newest first; a day without a challenge has none to show.
                    daily: day && day.date === new Date().toISOString().slice(0, 10) ? day : null
                };

                this.apply(body);
                this.fastSave("home", body);
            } catch (e) {
                // The cached page stays on screen when the API is down.
            } finally {
                this.loading = false;
            }
        }
    });
</script>
