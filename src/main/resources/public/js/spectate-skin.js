/* Live spectator skin manifest loader and sprite derivation helpers. */
(function () {
    "use strict";
    var ns = window.__konekoSpectate = window.__konekoSpectate || {};
    // ------------------------------------------------------------------ the skin (the pictures of the best-play videos)

    /*
     * The same pictures bancho.jar's replay renderer draws with (SkinSet.java): the server skin, with the bundled
     * default skin behind it. tools/sync-spectate-skin.js copies them to /spectate-skin/ and writes skin.json, which
     * holds each picture's size, its "logical" factor (0.5 for @2x files) and the skin.ini values the renderer reads.
     */
    var SKIN_BASE = "/spectate-skin/";
    var SKIN_VERSION = "1";

    function Skin(manifest) {
        this.ini = manifest.ini || {};
        this.meta = manifest.sprites || {};
        this.pics = {};
        this.derived = {};
        this.spinnerReady = false;
    }

    /** Loads one group of pictures; one that cannot be had is left out, and is then simply not drawn. */
    Skin.prototype.load = function (group) {
        var self = this;

        var jobs = Object.keys(this.meta).filter(function (n) { return self.meta[n].group === group; }).map(function (name) {
            return new Promise(function (resolve) {
                var m = self.meta[name];
                var el = new Image();

                el.onload = function () {
                    self.pics[name] = {
                        el: el, pw: m.w, ph: m.h, logical: m.logical, w: m.w * m.logical, h: m.h * m.logical,
                        // the skin hides an element by giving it a picture of one transparent pixel
                        hidden: m.w <= 2 && m.h <= 2, main: !!m.main
                    };
                    resolve();
                };
                el.onerror = function () { resolve(); };
                el.src = SKIN_BASE + name + ".png?v=" + SKIN_VERSION;
            });
        });

        return Promise.all(jobs);
    };

    Skin.prototype.get = function (name) {
        return this.pics[name] || null;
    };

    /** True when the server skin itself draws it: not hidden, and not left to the default skin. */
    Skin.prototype.has = function (name) {
        var p = this.pics[name];
        return !!p && !p.hidden && p.main;
    };

    function derive(skin, key, name, paint) {
        if (key in skin.derived) return skin.derived[key];

        var base = skin.pics[name];

        if (!base) return null;

        var c = document.createElement("canvas");
        c.width = base.pw;
        c.height = base.ph;
        paint(c.getContext("2d"), base.el, c);

        skin.derived[key] = {
            el: c, pw: base.pw, ph: base.ph, logical: base.logical, w: base.w, h: base.h, hidden: base.hidden, main: base.main
        };

        return skin.derived[key];
    }

    /** The picture multiplied by a colour, alpha kept (SkinSet.tinted). */
    Skin.prototype.tinted = function (name, rgb) {
        return derive(this, name + "#" + rgb.join(","), name, function (x, el, c) {
            x.drawImage(el, 0, 0);
            x.globalCompositeOperation = "multiply";
            x.fillStyle = "rgb(" + rgb.join(",") + ")";
            x.fillRect(0, 0, c.width, c.height);
            x.globalCompositeOperation = "destination-in";
            x.drawImage(el, 0, 0);
        });
    };

    /** The picture's shape painted a single colour (SkinSet.recolored), for the lit state of the dark keys. */
    Skin.prototype.recolored = function (name, rgb) {
        return derive(this, "flat:" + name + "#" + rgb.join(","), name, function (x, el, c) {
            x.drawImage(el, 0, 0);
            x.globalCompositeOperation = "source-in";
            x.fillStyle = "rgb(" + rgb.join(",") + ")";
            x.fillRect(0, 0, c.width, c.height);
        });
    };

    var skinPromise = null;

    /** One skin for the whole page: fetched once, whatever number of plays are watched. */
    function loadSkin() {
        if (skinPromise) return skinPromise;

        skinPromise = fetch(SKIN_BASE + "skin.json?v=" + SKIN_VERSION).then(function (r) {
            if (!r.ok) throw new Error(String(r.status));

            return r.json();
        }).then(function (manifest) {
            var skin = new Skin(manifest);

            // what a play needs comes first; the big spinner pictures follow while the first notes are drawn
            return skin.load("core").then(function () {
                skin.load("spinner").then(function () { skin.spinnerReady = true; });

                return skin;
            });
        });

        // a failure is not kept: the next play tries again
        skinPromise.catch(function () { skinPromise = null; });

        return skinPromise;
    }

    ns.loadSkin = loadSkin;
})();
