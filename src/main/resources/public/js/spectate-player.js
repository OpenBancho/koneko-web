/*
 * Live spectator player controller and public window.KonekoSpectate API.
 * Requires spectate-map.js, spectate-skin.js, and spectate-render.js loaded first.
 */
(function () {
    "use strict";
    var ns = window.__konekoSpectate = window.__konekoSpectate || {};
    var modsFromBits = ns.modsFromBits;
    var rateOf = ns.rateOf;
    var parseOsu = ns.parseOsu;
    var prepare = ns.prepare;
    var loadSkin = ns.loadSkin;
    // ------------------------------------------------------------------ the player

    var START_BUFFER = 900;  // beatmap ms gathered before playback starts
    var DELAY = 1600;         // how far behind the newest frame playback runs
    var MAX_LAG = 5000;       // further behind than this, jump ahead
    var MAX_FRAMES = 60000;
    var ASSET_TIMEOUT = 10000; // ms a background or a song may take before the play goes ahead without it
    var SKIN_TIMEOUT = 15000;  // ms the skin may take; after that the play is drawn with plain shapes

    function Player(canvas) {
        this.canvas = canvas;
        this.ctx = canvas.getContext("2d");
        this.view = null;
        this.opts = { mods: [], rate: 1, mode: 0, source: "stable" };
        this.audio = null;
        this.soundOn = false;
        this.bg = null;
        // What the play needs before it is drawn: "none" (not wanted), "loading", "ready" or "failed".
        // reset() leaves these alone: a retry of the same map must not load it again.
        this.assets = { map: "none", bg: "none", audio: "none", skin: "loading" };
        this.skin = null;
        this.clipStart = 0;
        this.reset();

        var self = this;
        var skinTimer = setTimeout(function () {
            if (self.assets.skin === "loading") self.assets.skin = "failed";
        }, SKIN_TIMEOUT);

        // a skin that arrives after the timeout is still used from then on
        loadSkin().then(function (skin) {
            clearTimeout(skinTimer);

            if (self.destroyed) return;

            self.skin = skin;
            self.assets.skin = "ready";
        }, function () {
            clearTimeout(skinTimer);
            self.assets.skin = "failed";
        });

        this._tick = this.tick.bind(this);
        this._last = performance.now();
        this._raf = requestAnimationFrame(this._tick);
    }

    Player.prototype.reset = function () {
        this.frames = [];          // [time, x, y, keys], sorted by time
        this.scores = [];          // score frames, sorted by time
        this.started = false;
        this.buffering = true;
        this.time = 0;
        this.cursorIdx = 0;
        this.keyIdx = 0;
        this.keyCounts = [0, 0, 0, 0];
        this.keyDown = [false, false, false, false];
        this.lastKeys = 0;
        this.judgeAt = 0;
        this.judgePrev = null;
        this.finished = null;

        if (this.view) {
            this.view.objects.forEach(function (o) { o.judge = null; });
        }
    };

    /**
     * The map of the play being watched. Frames that came before the .osu did are kept (a late viewer is sent seconds
     * of them at once), and the score frames held so far are judged against it. A different play is reset() first.
     */
    Player.prototype.setMap = function (map, opts) {
        this.opts = Object.assign({ mods: [], rate: 1, mode: 0, source: "stable" }, opts || {});
        this.view = map && this.opts.mode === 0 ? prepare(map, this.opts) : null;
        this.map = map || null;
        this.judgeAt = 0;
        this.judgePrev = null;
        this.assets.map = "ready";

        for (var i = 0; i < this.scores.length; i++) this.judge(this.scores[i]);
    };

    /** A new play is about to load its files: nothing is drawn until all of them are settled (see isReady). */
    Player.prototype.beginLoad = function () {
        this.assets.map = "loading";
        this.assets.bg = "none";
        this.assets.audio = "none";
        this.map = null;
        this.view = null;
    };

    /** The map could not be fetched or read: the play cannot be drawn. */
    Player.prototype.failMap = function () {
        this.assets.map = "failed";
    };

    /**
     * Ready to draw: the map is parsed, and the background and the song are each either loaded or given up on (a map
     * with no background, or a slow song, must not hold the play back forever; that is a missing extra, not the play).
     */
    Player.prototype.isReady = function () {
        var a = this.assets;

        return a.map === "ready" && a.bg !== "loading" && a.audio !== "loading" && a.skin !== "loading";
    };

    /** The names of what is still being waited for, for the page to say so. */
    Player.prototype.pending = function () {
        var a = this.assets, out = [];

        if (a.map === "loading") out.push("map");
        if (a.bg === "loading") out.push("background");
        if (a.audio === "loading") out.push("song");
        if (a.skin === "loading") out.push("skin");

        return out;
    };

    /** The mods and mode of the play while its map is still loading, so the clock runs at the right rate. */
    Player.prototype.setOptions = function (opts) {
        this.opts = Object.assign({ mods: [], rate: 1, mode: 0, source: "stable" }, opts || {});
    };

    Player.prototype.setBackground = function (url) {
        var self = this;
        this.bg = null;
        this.assets.bg = url ? "loading" : "none";

        if (!url) return;

        var img = new Image();
        var timer = null;

        // only the newest request may settle the state; an answer for a map already left behind is ignored
        function settle(state) {
            clearTimeout(timer);

            if (self._bgImg !== img) return;

            if (state === "ready") self.bg = img;
            self.assets.bg = state;
        }

        this._bgImg = img;
        img.onload = function () { settle("ready"); };
        img.onerror = function () { settle("failed"); };
        timer = setTimeout(function () { settle("failed"); }, ASSET_TIMEOUT);
        img.src = url;
    };

    Player.prototype.setAudio = function (url) {
        if (this.audio) {
            this.audio.pause();
            this.audio.removeAttribute("src");
            this.audio.load();
        }

        this.audio = null;
        this.assets.audio = url ? "loading" : "none";

        if (!url) return;

        var self = this;
        var a = new Audio();
        var timer = null;

        function settle(state) {
            clearTimeout(timer);

            if (self.audio === a && self.assets.audio === "loading") self.assets.audio = state;
        }

        a.preload = "auto";
        a.volume = 0.6;
        a.addEventListener("canplay", function () { settle("ready"); });
        a.addEventListener("error", function () { settle("failed"); });
        timer = setTimeout(function () { settle("failed"); }, ASSET_TIMEOUT);
        this.audio = a;
        a.src = url;
    };

    Player.prototype.setSound = function (on) {
        this.soundOn = !!on;

        if (!on && this.audio) this.audio.pause();
    };

    Player.prototype.finish = function (reason) {
        this.finished = reason || "passed";
    };

    Player.prototype.pushFrames = function (bundle) {
        if (!bundle) return;

        var incoming = bundle.frames || [];

        if (bundle.action === "newsong") {
            this.reset();
        }

        if (incoming.length) {
            var newest = this.frames.length ? this.frames[this.frames.length - 1][0] : -Infinity;

            // time running back by seconds: a retry; start over
            if (incoming[0][0] < newest - 3000) {
                this.reset();
                newest = -Infinity;
            }

            for (var i = 0; i < incoming.length; i++) {
                var f = incoming[i];

                if (!isFinite(f[0])) continue;

                if (f[0] >= newest) {
                    this.frames.push(f);
                    newest = f[0];
                } else {
                    // a late frame inside what is held: put it in its place
                    var at = this.frames.length;
                    while (at > 0 && this.frames[at - 1][0] > f[0]) at--;
                    this.frames.splice(at, 0, f);
                }
            }

            if (this.frames.length > MAX_FRAMES) {
                var drop = this.frames.length - MAX_FRAMES;
                this.frames.splice(0, drop);
                this.cursorIdx = Math.max(0, this.cursorIdx - drop);
                this.keyIdx = Math.max(0, this.keyIdx - drop);
            }
        }

        if (bundle.score) {
            this.scores.push(bundle.score);
            this.judge(bundle.score);
        }

        if (bundle.action === "completion") this.finished = "passed";
        if (bundle.action === "fail") this.finished = "failed";
        if (bundle.action === "newsong" || incoming.length) this.finished = null;
    };

    /**
     * The score frames say how many 300s, 100s, 50s and misses there are, not on which object. The objects are
     * judged in order, so the new judgements go to the next objects due: exact for single hits, close for bursts.
     */
    Player.prototype.judge = function (score) {
        var view = this.view;

        if (!view) return;

        var prev = this.judgePrev || { n300: 0, n100: 0, n50: 0, miss: 0 };
        var add = [
            ["miss", (score.miss || 0) - prev.miss],
            ["50", (score.n50 || 0) - prev.n50],
            ["100", (score.n100 || 0) - prev.n100],
            ["300", (score.n300 || 0) - prev.n300]
        ];

        this.judgePrev = { n300: score.n300 || 0, n100: score.n100 || 0, n50: score.n50 || 0, miss: score.miss || 0 };

        for (var k = 0; k < add.length; k++) {
            for (var c = 0; c < add[k][1] && this.judgeAt < view.byJudge.length; c++) {
                view.byJudge[this.judgeAt++].judge = add[k][0];
            }
        }
    };

    Player.prototype.info = function () {
        var newest = this.frames.length ? this.frames[this.frames.length - 1][0] : 0;

        return {
            started: this.started,
            ready: this.isReady(),
            pending: this.pending(),
            buffering: this.buffering,
            time: this.time,
            lag: newest - this.time,
            hasFrames: this.frames.length > 0,
            finished: this.finished,
            progress: this.view && this.view.last > this.view.first
                ? Math.max(0, Math.min(1, (this.time - this.view.first) / (this.view.last - this.view.first))) : 0
        };
    };

    Player.prototype.destroy = function () {
        cancelAnimationFrame(this._raf);
        this.setAudio(null);
        this.frames = [];
        this.destroyed = true;
    };

    // ------------------------------------------------------------------ clock

    Player.prototype.advance = function (wallMs) {
        var rate = this.opts.rate || 1;

        // the frames are kept meanwhile; the play starts from the live position once everything is in
        if (!this.started && !this.isReady()) {
            this.buffering = true;
            return;
        }

        if (!this.frames.length) {
            this.buffering = true;
            return;
        }

        var first = this.frames[0][0];
        var newest = this.frames[this.frames.length - 1][0];

        if (!this.started) {
            // a late viewer is given seconds at once and may start right away; a fresh play gathers a little first
            if (newest - first < START_BUFFER * rate && !this.finished) return;

            this.started = true;
            this.time = Math.max(first, newest - DELAY * rate);
            this.clipStart = this.time; // the mod icons are shown for the first seconds from here
        }

        var lag = newest - this.time;
        var speed = 1;

        // drift back toward DELAY behind the newest frame without a visible jump
        if (lag > DELAY * rate * 1.5) speed = 1.06;
        else if (lag < DELAY * rate * 0.4) speed = 0.94;

        var next = this.time + wallMs * rate * speed;

        if (lag > MAX_LAG * rate) {
            next = newest - DELAY * rate;
        }

        if (next >= newest) {
            // ran out of frames: the player paused, or the network is late
            this.time = newest;
            this.buffering = !this.finished;
        } else {
            this.time = next;
            this.buffering = false;
        }
    };

    Player.prototype.syncAudio = function () {
        var a = this.audio;

        if (!a) return;

        var rate = this.opts.rate || 1;
        var want = this.time / 1000;
        var shouldPlay = this.soundOn && this.started && !this.buffering && !this.finished && want >= 0
            && !document.hidden;

        if (!shouldPlay) {
            if (!a.paused) a.pause();
            return;
        }

        var nc = (this.opts.mods || []).indexOf("NC") >= 0 || (this.opts.mods || []).indexOf("DC") >= 0;

        if (a.playbackRate !== rate) a.playbackRate = rate;
        if ("preservesPitch" in a) a.preservesPitch = !nc;

        if (a.duration && want > a.duration) {
            a.pause();
            return;
        }

        if (Math.abs(a.currentTime - want) > 0.09) {
            try {
                a.currentTime = want;
            } catch (e) {
                // not seekable yet
            }
        }

        if (a.paused) {
            var p = a.play();
            if (p && p.catch) p.catch(function () {});
        }
    };

    // ------------------------------------------------------------------ frames at a time

    Player.prototype.indexAt = function (t, hint) {
        var f = this.frames;
        var i = Math.min(Math.max(0, hint || 0), f.length - 1);

        if (i < 0) return -1;

        // playback moves forward a little each tick: walk from the last index, search on a jump
        if (f[i][0] <= t && (i + 1 >= f.length || f[i + 1][0] > t)) return i;

        if (f[i][0] <= t && i + 8 < f.length && f[i + 8][0] > t) {
            while (i + 1 < f.length && f[i + 1][0] <= t) i++;
            return i;
        }

        var lo = 0, hi = f.length - 1;

        if (f[0][0] > t) return -1;

        while (lo < hi) {
            var mid = (lo + hi + 1) >> 1;
            if (f[mid][0] <= t) lo = mid; else hi = mid - 1;
        }

        return lo;
    };

    Player.prototype.cursorAt = function (t) {
        var f = this.frames;
        var i = this.indexAt(t, this.cursorIdx);

        if (i < 0) return f.length ? [f[0][1], f[0][2]] : [256, 192];

        var a = f[i];
        var b = f[i + 1];

        if (!b || b[0] <= a[0] || b[0] - a[0] > 250) return [a[1], a[2]];

        var k = (t - a[0]) / (b[0] - a[0]);
        return [a[1] + (b[1] - a[1]) * k, a[2] + (b[2] - a[2]) * k];
    };

    // keys: K1 (4, with M1), K2 (8, with M2), M1 (1), M2 (2)
    function keysOf(bits) {
        var k1 = (bits & 4) !== 0, k2 = (bits & 8) !== 0;
        return [k1, k2, (bits & 1) !== 0 && !k1, (bits & 2) !== 0 && !k2];
    }

    Player.prototype.updateKeys = function () {
        var f = this.frames;
        var end = this.indexAt(this.time, this.keyIdx);

        if (end < this.keyIdx - 1) {
            // a jump back: counts start over
            this.keyIdx = 0;
            this.keyCounts = [0, 0, 0, 0];
            this.lastKeys = 0;
        }

        for (var i = this.keyIdx; i <= end && i < f.length; i++) {
            var now = keysOf(f[i][3]);
            var before = keysOf(this.lastKeys);

            for (var k = 0; k < 4; k++) {
                if (now[k] && !before[k]) this.keyCounts[k]++;
            }

            this.lastKeys = f[i][3];
        }

        this.keyIdx = Math.max(this.keyIdx, end + 1);
        this.keyDown = keysOf(end >= 0 && f[end] ? f[end][3] : 0);
        this.cursorIdx = Math.max(0, end);
    };

    Player.prototype.scoreAt = function (t) {
        var s = this.scores;
        var best = null;

        for (var i = s.length - 1; i >= 0; i--) {
            if (s[i].time <= t) {
                best = s[i];
                break;
            }
        }

        // drop what can no longer be shown
        if (s.length > 4000) s.splice(0, s.length - 4000);

        return best;
    };

    ns.attachRender(Player);

    window.KonekoSpectate = {
        Player: Player,
        parseOsu: parseOsu,
        modsFromBits: modsFromBits,
        rateOf: rateOf,
        accuracyOf: ns.accuracyOf,
        // for tests and plugins
        prepare: prepare,
        ballAt: ns.ballAt
    };
})();
