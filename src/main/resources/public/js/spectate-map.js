/* Live spectator beatmap parser, mods, slider curves, and stacking helpers. */
(function () {
    "use strict";
    var ns = window.__konekoSpectate = window.__konekoSpectate || {};

    // ------------------------------------------------------------------ mods

    var MOD_BITS = [
        [1, "NF"], [2, "EZ"], [4, "TD"], [8, "HD"], [16, "HR"], [32, "SD"], [64, "DT"], [128, "RX"],
        [256, "HT"], [512, "NC"], [1024, "FL"], [2048, "AT"], [4096, "SO"], [8192, "AP"], [16384, "PF"],
        [1048576, "FI"], [4194304, "CN"], [536870912, "V2"], [1073741824, "MR"]
    ];

    function modsFromBits(bits) {
        var out = [];
        bits = Number(bits) || 0;

        MOD_BITS.forEach(function (m) {
            if (bits & m[0]) out.push(m[1]);
        });

        // NC carries the DT bit, PF the SD bit: show the stronger one only
        if (out.indexOf("NC") >= 0) out.splice(out.indexOf("DT"), out.indexOf("DT") >= 0 ? 1 : 0);
        if (out.indexOf("PF") >= 0) out.splice(out.indexOf("SD"), out.indexOf("SD") >= 0 ? 1 : 0);

        return out;
    }

    function rateOf(mods) {
        if (mods.indexOf("DT") >= 0 || mods.indexOf("NC") >= 0) return 1.5;
        if (mods.indexOf("HT") >= 0 || mods.indexOf("DC") >= 0) return 0.75;
        return 1;
    }

    // ------------------------------------------------------------------ slider curves (SliderCurve.java)

    function same(a, b) {
        return a[0] === b[0] && a[1] === b[1];
    }

    function addAll(out, add) {
        for (var i = 0; i < add.length; i++) {
            if (!out.length || !same(out[out.length - 1], add[i])) out.push(add[i]);
        }
    }

    function sampleBezier(c) {
        var len = 0;
        for (var i = 1; i < c.length; i++) len += Math.hypot(c[i][0] - c[i - 1][0], c[i][1] - c[i - 1][1]);

        var steps = Math.max(8, Math.min(200, Math.floor(len / 4)));
        var n = c.length;
        var bx = new Array(n), by = new Array(n);
        var out = [];

        for (var s = 0; s <= steps; s++) {
            var t = s / steps;

            for (var j = 0; j < n; j++) {
                bx[j] = c[j][0];
                by[j] = c[j][1];
            }

            for (var k = 1; k < n; k++) {
                for (var m = 0; m < n - k; m++) {
                    bx[m] += (bx[m + 1] - bx[m]) * t;
                    by[m] += (by[m + 1] - by[m]) * t;
                }
            }

            out.push([bx[0], by[0]]);
        }

        return out;
    }

    // a bezier slider is several curves joined where a point is written twice
    function bezier(pts) {
        var out = [];
        var run = [];

        for (var i = 0; i < pts.length; i++) {
            run.push(pts[i]);
            var last = i === pts.length - 1;

            if (last || same(pts[i], pts[i + 1])) {
                addAll(out, run.length === 2 ? run : sampleBezier(run));
                run = [];
            }
        }

        return out;
    }

    function perfect(p) {
        var a = p[0], b = p[1], c = p[2];
        var d = 2 * (a[0] * (b[1] - c[1]) + b[0] * (c[1] - a[1]) + c[0] * (a[1] - b[1]));

        if (Math.abs(d) < 1e-6) return bezier(p);

        var a2 = a[0] * a[0] + a[1] * a[1];
        var b2 = b[0] * b[0] + b[1] * b[1];
        var c2 = c[0] * c[0] + c[1] * c[1];
        var cx = (a2 * (b[1] - c[1]) + b2 * (c[1] - a[1]) + c2 * (a[1] - b[1])) / d;
        var cy = (a2 * (c[0] - b[0]) + b2 * (a[0] - c[0]) + c2 * (b[0] - a[0])) / d;
        var r = Math.hypot(a[0] - cx, a[1] - cy);

        var t0 = Math.atan2(a[1] - cy, a[0] - cx);
        var t1 = Math.atan2(b[1] - cy, b[0] - cx);
        var t2 = Math.atan2(c[1] - cy, c[0] - cx);
        var twoPi = 2 * Math.PI;
        var ccwToC = ((t2 - t0) % twoPi + twoPi) % twoPi;
        var ccwToB = ((t1 - t0) % twoPi + twoPi) % twoPi;
        var span = ccwToB <= ccwToC ? ccwToC : ccwToC - twoPi;

        var steps = Math.max(8, Math.floor(Math.abs(span) * r / 4));
        var out = [];

        for (var i = 0; i <= steps; i++) {
            var t = t0 + span * i / steps;
            out.push([cx + r * Math.cos(t), cy + r * Math.sin(t)]);
        }

        return out;
    }

    function catmull(pts) {
        var out = [];

        for (var i = 0; i < pts.length - 1; i++) {
            var p0 = pts[Math.max(i - 1, 0)], p1 = pts[i], p2 = pts[i + 1], p3 = pts[Math.min(i + 2, pts.length - 1)];

            for (var s = 0; s <= 20; s++) {
                var t = s / 20, t2 = t * t, t3 = t2 * t;
                out.push([
                    0.5 * ((2 * p1[0]) + (-p0[0] + p2[0]) * t + (2 * p0[0] - 5 * p1[0] + 4 * p2[0] - p3[0]) * t2
                        + (-p0[0] + 3 * p1[0] - 3 * p2[0] + p3[0]) * t3),
                    0.5 * ((2 * p1[1]) + (-p0[1] + p2[1]) * t + (2 * p0[1] - 5 * p1[1] + 4 * p2[1] - p3[1]) * t2
                        + (-p0[1] + 3 * p1[1] - 3 * p2[1] + p3[1]) * t3)
                ]);
            }
        }

        return out;
    }

    function flatten(kind, pts) {
        if (pts.length < 2) return pts.slice();
        if (kind === "L") return pts.slice();
        if (kind === "P") return pts.length === 3 ? perfect(pts) : bezier(pts);
        if (kind === "C") return catmull(pts);
        return bezier(pts);
    }

    // cut to the slider's length, or extend the last segment when the curve is shorter
    function fitLength(poly, length) {
        if (!poly.length) return [];

        var out = [poly[0]];
        var acc = 0;

        for (var i = 1; i < poly.length; i++) {
            var a = poly[i - 1], b = poly[i];
            var seg = Math.hypot(b[0] - a[0], b[1] - a[1]);

            if (acc + seg >= length) {
                var t = seg <= 0 ? 0 : (length - acc) / seg;
                out.push([a[0] + (b[0] - a[0]) * t, a[1] + (b[1] - a[1]) * t]);
                return out;
            }

            acc += seg;
            out.push(b);
        }

        if (acc < length && out.length >= 2) {
            var p = out[out.length - 2], q = out[out.length - 1];
            var sg = Math.hypot(q[0] - p[0], q[1] - p[1]);

            if (sg > 0) {
                var k = (length - acc) / sg;
                out.push([q[0] + (q[0] - p[0]) * k, q[1] + (q[1] - p[1]) * k]);
            }
        }

        return out;
    }

    // ------------------------------------------------------------------ the beatmap (OsuMap.java)

    var CIRCLE = 0, SLIDER = 1, SPINNER = 2;

    function kv(line) {
        var i = line.indexOf(":");
        return i < 0 ? [line, ""] : [line.substring(0, i).trim(), line.substring(i + 1).trim()];
    }

    function parseOsu(text) {
        var m = {
            title: "", artist: "", version: "", creator: "", audioFile: "",
            hp: 5, cs: 5, od: 5, ar: null, sliderMultiplier: 1.4, sliderTickRate: 1, stackLeniency: 0.7,
            mode: 0, formatVersion: 14, objects: [], comboColors: [], ownColors: false, breaks: [], timing: []
        };
        var section = "";
        var lines = String(text || "").split(/\r?\n/);

        var first = (lines[0] || "").match(/osu file format v(\d+)/);
        if (first) m.formatVersion = Number(first[1]);

        for (var li = 0; li < lines.length; li++) {
            var line = lines[li].trim();

            if (!line || line.indexOf("//") === 0) continue;

            if (line[0] === "[" && line[line.length - 1] === "]") {
                section = line.substring(1, line.length - 1);
                continue;
            }

            try {
                var p;

                if (section === "General") {
                    p = kv(line);
                    if (p[0] === "AudioFilename") m.audioFile = p[1];
                    else if (p[0] === "StackLeniency") m.stackLeniency = Number(p[1]);
                    else if (p[0] === "Mode") m.mode = Number(p[1]);
                } else if (section === "Metadata") {
                    p = kv(line);
                    if (p[0] === "Title") m.title = p[1];
                    else if (p[0] === "Artist") m.artist = p[1];
                    else if (p[0] === "Creator") m.creator = p[1];
                    else if (p[0] === "Version") m.version = p[1];
                } else if (section === "Difficulty") {
                    p = kv(line);
                    var v = Number(p[1]);
                    if (p[0] === "HPDrainRate") m.hp = v;
                    else if (p[0] === "CircleSize") m.cs = v;
                    else if (p[0] === "OverallDifficulty") m.od = v;
                    else if (p[0] === "ApproachRate") m.ar = v;
                    else if (p[0] === "SliderMultiplier") m.sliderMultiplier = v;
                    else if (p[0] === "SliderTickRate") m.sliderTickRate = v;
                } else if (section === "Events") {
                    p = line.split(",");
                    if (p.length >= 3 && (p[0] === "2" || p[0] === "Break")) m.breaks.push([Number(p[1]), Number(p[2])]);
                } else if (section === "TimingPoints") {
                    p = line.split(",");
                    var bl = Number(p[1]);
                    var red = p.length < 7 || p[6].trim() === "1";
                    m.timing.push({ time: Number(p[0]), beatLength: bl, red: red });
                } else if (section === "Colours") {
                    p = kv(line);
                    if (p[0].indexOf("Combo") === 0) {
                        var c = p[1].split(",").map(Number);
                        m.comboColors.push("rgb(" + c[0] + "," + c[1] + "," + c[2] + ")");
                        m.ownColors = true;
                    }
                } else if (section === "HitObjects") {
                    hitObject(m, line);
                }
            } catch (e) {
                // one malformed line must not lose the whole map
            }
        }

        // maps older than v8 have no approach rate: it is the overall difficulty
        if (m.ar === null) m.ar = m.od;

        finish(m);
        return m;
    }

    function hitObject(m, line) {
        var p = line.split(",");
        var o = {
            x: Number(p[0]), y: Number(p[1]), time: Number(p[2]), type: CIRCLE, endTime: 0,
            newCombo: (Number(p[3]) & 4) !== 0, comboSkip: (Number(p[3]) >> 4) & 7,
            slides: 1, pixelLength: 0, path: null, dist: null, stack: 0
        };
        var type = Number(p[3]);

        if (type & 1) {
            o.type = CIRCLE;
            o.endTime = o.time;
        } else if (type & 2) {
            o.type = SLIDER;
            var curve = p[5].split("|");
            var pts = [[o.x, o.y]];

            for (var i = 1; i < curve.length; i++) {
                var xy = curve[i].split(":");
                pts.push([Number(xy[0]), Number(xy[1])]);
            }

            o.kind = curve[0][0];
            o.slides = Math.max(1, Number(p[6]) || 1);
            o.pixelLength = Number(p[7]) || 0;
            o.controls = pts;
        } else if (type & 8) {
            o.type = SPINNER;
            o.x = 256;
            o.y = 192;
            o.endTime = Number(p[5]);
        } else {
            return;
        }

        m.objects.push(o);
    }

    // timing at t: beat length of the red line, slider velocity of the green line after it (a red line resets it)
    function timingAt(m, t) {
        var beat = 500, sv = 1, found = false;

        for (var i = 0; i < m.timing.length; i++) {
            var tp = m.timing[i];

            // objects take the timing point they sit on; a hair of tolerance for rounded times
            if (tp.time > t + 1) break;

            if (tp.red) {
                if (tp.beatLength > 0) beat = tp.beatLength;
                sv = 1;
                found = true;
            } else if (tp.beatLength < 0) {
                sv = Math.min(10, Math.max(0.1, -100 / tp.beatLength));
            }
        }

        if (!found) {
            for (var j = 0; j < m.timing.length; j++) {
                if (m.timing[j].red && m.timing[j].beatLength > 0) {
                    beat = m.timing[j].beatLength;
                    break;
                }
            }
        }

        return { beat: beat, sv: sv };
    }

    function finish(m) {
        m.timing.sort(function (a, b) {
            return a.time - b.time || (a.red === b.red ? 0 : a.red ? -1 : 1);
        });
        m.objects.sort(function (a, b) { return a.time - b.time; });

        if (!m.comboColors.length) {
            m.comboColors = ["rgb(255,192,0)", "rgb(0,202,0)", "rgb(18,124,255)", "rgb(242,24,57)"];
        }

        var combo = 0, colour = 0;

        m.objects.forEach(function (o, i) {
            if (o.type === SLIDER) {
                var poly = fitLength(flatten(o.kind, o.controls), o.pixelLength);
                o.path = poly;
                o.dist = [0];

                for (var k = 1; k < poly.length; k++) {
                    o.dist.push(o.dist[k - 1] + Math.hypot(poly[k][0] - poly[k - 1][0], poly[k][1] - poly[k - 1][1]));
                }

                var tm = timingAt(m, o.time);
                var velocity = m.sliderMultiplier * 100 * tm.sv;
                o.spanDuration = o.pixelLength / velocity * tm.beat;
                o.endTime = o.time + o.spanDuration * o.slides;
                o.ticks = [];

                var tickSpan = tm.beat / m.sliderTickRate;

                if (tickSpan > 0 && o.spanDuration > 0) {
                    for (var t = tickSpan; t < o.spanDuration - 10 && o.ticks.length < 64; t += tickSpan) {
                        o.ticks.push(t / o.spanDuration);
                    }
                }
            }

            if (o.newCombo || i === 0 || o.type === SPINNER) {
                combo = 0;
                if (i > 0) colour += 1 + o.comboSkip;
            }

            combo++;
            o.comboNumber = combo;
            o.comboIndex = colour % m.comboColors.length;
            o.colour = m.comboColors[o.comboIndex];
        });

        m.objects.forEach(function (o, i) {
            var next = m.objects[i + 1];
            // follow points join objects of one combo
            o.followNext = !!(next && !next.newCombo && next.type !== SPINNER && o.type !== SPINNER);
        });
    }

    function pointAt(o, frac) {
        var path = o.path;

        if (!path || !path.length) return [o.x, o.y];

        var dist = o.dist;
        var target = frac * dist[dist.length - 1];
        var lo = 0, hi = dist.length - 1;

        while (lo < hi) {
            var mid = (lo + hi) >> 1;
            if (dist[mid] < target) lo = mid + 1; else hi = mid;
        }

        if (lo === 0) return [path[0][0], path[0][1]];

        var seg = dist[lo] - dist[lo - 1];
        var t = seg <= 0 ? 0 : (target - dist[lo - 1]) / seg;
        return [path[lo - 1][0] + (path[lo][0] - path[lo - 1][0]) * t, path[lo - 1][1] + (path[lo][1] - path[lo - 1][1]) * t];
    }

    function ballAt(o, progress) {
        var span = Math.min(o.slides, Math.max(0, progress));
        var n = Math.floor(span);
        var frac = span - n;

        if (n >= o.slides) {
            n = o.slides - 1;
            frac = 1;
        }

        if (n & 1) frac = 1 - frac;

        return pointAt(o, frac);
    }

    function endPosition(o) {
        if (o.type !== SLIDER) return [o.x, o.y];
        return pointAt(o, o.slides % 2 === 1 ? 1 : 0);
    }

    // ------------------------------------------------------------------ the map as this play sees it

    /**
     * Applies the mods to a copy of the map: flips it for HR, scales the difficulty, and stacks the objects. The
     * cursor frames are recorded on the playfield the player saw, so the map is moved to match them, not the other
     * way round.
     */
    function prepare(map, opts) {
        var mods = opts.mods || [];
        var hr = mods.indexOf("HR") >= 0;
        var ez = mods.indexOf("EZ") >= 0;
        var cs = map.cs, ar = map.ar, od = map.od;
        var da = opts.difficulty || {};

        if (da.circle_size) cs = da.circle_size;
        if (da.approach_rate) ar = da.approach_rate;
        if (da.overall_difficulty) od = da.overall_difficulty;

        if (hr) {
            cs = Math.min(10, cs * 1.3);
            ar = Math.min(10, ar * 1.4);
            od = Math.min(10, od * 1.4);
        } else if (ez) {
            cs *= 0.5;
            ar *= 0.5;
            od *= 0.5;
        }

        var radius = 54.4 - 4.48 * cs;
        var preempt = ar < 5 ? 1200 + 600 * (5 - ar) / 5 : ar === 5 ? 1200 : 1200 - 750 * (ar - 5) / 5;

        var objects = map.objects.map(function (o) {
            var c = Object.assign({}, o);

            if (hr) {
                c.y = 384 - c.y;
                if (c.path) c.path = c.path.map(function (p) { return [p[0], 384 - p[1]]; });
            }

            c.stack = 0;
            c.judge = null;
            return c;
        });

        stack(objects, preempt * map.stackLeniency, map.formatVersion);

        // stable moves stacks up-left on the screen before HR flips the playfield; lazer stacks after the flip
        var dir = hr && opts.source !== "lazer" ? -1 : 1;
        var unit = -radius / 10;

        objects.forEach(function (o) {
            if (!o.stack) return;

            var dx = o.stack * unit, dy = o.stack * unit * dir;
            o.x += dx;
            o.y += dy;
            if (o.path) o.path = o.path.map(function (p) { return [p[0] + dx, p[1] + dy]; });
        });

        // judgements are handed out in the order the game makes them: a slider at its end
        var byJudge = objects.filter(function (o) { return true; }).sort(function (a, b) {
            return a.endTime - b.endTime;
        });

        return {
            map: map, objects: objects, byJudge: byJudge, radius: radius, preempt: preempt,
            fadeIn: 400 * Math.min(1, preempt / 450), od: od, hd: mods.indexOf("HD") >= 0,
            w50: 200 - 10 * od,
            first: objects.length ? objects[0].time : 0,
            last: objects.length ? Math.max.apply(null, objects.map(function (o) { return o.endTime; })) : 0
        };
    }

    // osu! stacking (format v6 and later), so the cursor meets the circles where the player saw them
    function stack(objects, threshold, version) {
        var distance = 3;

        if (version < 6) return;

        for (var i = objects.length - 1; i > 0; i--) {
            var n = i;
            var oi = objects[i];

            if (oi.stack !== 0 || oi.type === SPINNER) continue;

            if (oi.type === CIRCLE) {
                while (--n >= 0) {
                    var on = objects[n];

                    if (on.type === SPINNER) continue;
                    if (oi.time - on.endTime > threshold) break;

                    var end = endPosition(on);

                    if (on.type === SLIDER && Math.hypot(end[0] - oi.x, end[1] - oi.y) < distance) {
                        var offset = oi.stack - on.stack + 1;

                        for (var j = n + 1; j <= i; j++) {
                            if (Math.hypot(end[0] - objects[j].x, end[1] - objects[j].y) < distance) {
                                objects[j].stack -= offset;
                            }
                        }

                        break;
                    }

                    if (Math.hypot(on.x - oi.x, on.y - oi.y) < distance) {
                        on.stack = oi.stack + 1;
                        oi = on;
                    }
                }
            } else if (oi.type === SLIDER) {
                while (--n >= 0) {
                    var os = objects[n];

                    if (os.type === SPINNER) continue;
                    if (oi.time - os.time > threshold) break;

                    var e = endPosition(os);

                    if (Math.hypot(e[0] - oi.x, e[1] - oi.y) < distance) {
                        os.stack = oi.stack + 1;
                        oi = os;
                    }
                }
            }
        }
    }

    ns.modsFromBits = modsFromBits;
    ns.rateOf = rateOf;
    ns.parseOsu = parseOsu;
    ns.prepare = prepare;
    ns.pointAt = pointAt;
    ns.ballAt = ballAt;
    ns.endPosition = endPosition;
})();
