<template id="settings-crop-dialog">
    <div class="avatar-editor-backdrop" v-if="openState"
        @click.self="close">
        <section class="avatar-editor" role="dialog" aria-modal="true"
            aria-labelledby="avatar-editor-title">
            <div class="avatar-editor-head">
                <div>
                    <h3 id="avatar-editor-title">
                        {{ target === "badge" ? "Crop badge picture"
                            : (target === "clan" ? "Crop clan picture" : target === "banner" ? "Crop profile banner"
                                : "Crop profile picture") }}
                    </h3>
                    <p class="muted small">
                        Drag a region, or move and resize it by its corners.
                        <template v-if="target === 'badge'">
                            The badge is a wide plate, so the middle of your
                            selection is kept at twice as wide as it is tall.
                        </template>
                        <template v-else-if="target === 'clan'">
                            The middle of your selection is kept at twice as wide
                            as it is tall.
                        </template>
                        <template v-else-if="target === 'banner'">
                            The banner is a wide strip, so the middle of your
                            selection is kept at four times as wide as it is tall.
                        </template>
                    </p>
                </div>
                <button class="avatar-editor-close" type="button"
                    @click="close" aria-label="Close">&times;</button>
            </div>

            <div ref="cropStage" class="avatar-crop-stage" :style="stageStyle"
                @pointerdown="beginSelection" @pointermove="dragSelection"
                @pointerup="endSelection" @pointercancel="endSelection">
                <img ref="cropImage" class="avatar-crop-image" :style="imageStyle"
                    :src="objectUrl" alt="" draggable="false"
                    @load="onCropImageLoad">

                <div class="avatar-crop-shade" v-if="crop.w > 0"
                    :style="shadeStyle"></div>

                <div class="avatar-crop-box" v-if="crop.w > 0"
                    :style="boxStyle" @pointerdown.stop="grabSelection($event, 'move')">
                    <span class="avatar-crop-handle handle-nw"
                        @pointerdown.stop="grabSelection($event, 'nw')"></span>
                    <span class="avatar-crop-handle handle-ne"
                        @pointerdown.stop="grabSelection($event, 'ne')"></span>
                    <span class="avatar-crop-handle handle-sw"
                        @pointerdown.stop="grabSelection($event, 'sw')"></span>
                    <span class="avatar-crop-handle handle-se"
                        @pointerdown.stop="grabSelection($event, 'se')"></span>
                </div>
            </div>

            <p class="muted small avatar-crop-size">Selection: {{ cropSizeLabel }}</p>

            <p class="form-error" v-if="error">{{ error }}</p>

            <div class="avatar-editor-actions">
                <button class="button button-ghost" type="button"
                    @click="resetSelection" :disabled="saving">Reset</button>
                <button class="button button-ghost" type="button"
                    @click="close" :disabled="saving">Cancel</button>
                <button class="button" type="button" @click="save"
                    :disabled="saving || crop.w < 16">
                    {{ saving ? "Saving…" : "Save picture" }}
                </button>
            </div>
        </section>
    </div>
</template>

<script>
    app.component("settings-crop-dialog", {
        template: "#settings-crop-dialog",
        emits: ["saved", "error"],
        data: () => ({
            openState: false,
            image: null,
            objectUrl: "",
            crop: { x: 0, y: 0, w: 0, h: 0 },
            stage: { w: 0, h: 0 },
            mode: "",
            pointerId: null,
            originX: 0,
            originY: 0,
            startCrop: null,
            saving: false,
            error: "",
            target: "avatar"
        }),
        computed: {
            boxStyle() {
                const crop = this.crop;
                return {
                    position: "absolute",
                    boxSizing: "border-box",
                    left: crop.x + "px",
                    top: crop.y + "px",
                    width: crop.w + "px",
                    height: crop.h + "px"
                };
            },
            shadeStyle() {
                const crop = this.crop;
                return {
                    position: "absolute",
                    inset: "0",
                    pointerEvents: "none",
                    clipPath: "polygon(0 0, 100% 0, 100% 100%, 0 100%, 0 " + crop.y + "px, "
                        + crop.x + "px " + crop.y + "px, "
                        + crop.x + "px " + (crop.y + crop.h) + "px, "
                        + (crop.x + crop.w) + "px " + (crop.y + crop.h) + "px, "
                        + (crop.x + crop.w) + "px " + crop.y + "px, 0 " + crop.y + "px)"
                };
            },
            stageStyle() {
                return {
                    position: "relative",
                    display: "block",
                    width: "fit-content",
                    maxWidth: "100%",
                    margin: "16px auto 10px",
                    overflow: "hidden",
                    touchAction: "none",
                    userSelect: "none"
                };
            },
            imageStyle() {
                return {
                    display: "block",
                    maxWidth: "100%",
                    maxHeight: "52vh",
                    width: "auto",
                    height: "auto"
                };
            },
            cropSizeLabel() {
                const source = this.sourceRect();
                if (!source) return "none";
                return source.w + " \u00d7 " + source.h + " px";
            }
        },
        methods: {
            open(file, target) {
                const allowed = ["image/png", "image/jpeg"];
                if (!allowed.includes(file.type)) {
                    this.$emit("error", "Choose a PNG or JPEG image.");
                    return;
                }
                if (file.size > 12 * 1024 * 1024) {
                    this.$emit("error", "The source image may be at most 12 MB.");
                    return;
                }

                const minSide = target === "badge" ? 16 : target === "clan" ? 60 : (target === "banner" ? 50 : 64);
                const objectUrl = URL.createObjectURL(file);
                const image = new Image();
                image.onload = () => {
                    if (image.naturalWidth < minSide || image.naturalHeight < minSide
                        || image.naturalWidth > 8192 || image.naturalHeight > 8192
                        || image.naturalWidth * image.naturalHeight > 40000000) {
                        URL.revokeObjectURL(objectUrl);
                        this.$emit("error", "Use an image between " + minSide
                            + "px and 8192px (40 megapixels max).");
                        return;
                    }

                    this.target = target;
                    this.image = image;
                    this.objectUrl = objectUrl;
                    this.crop = { x: 0, y: 0, w: 0, h: 0 };
                    this.error = "";
                    this.openState = true;
                    this.$nextTick(() => {
                        this.measureStage();
                        this.resetSelection();
                        const closeBtn = this.$el && this.$el.querySelector && this.$el.querySelector(".avatar-editor-close");
                        if (closeBtn) closeBtn.focus();
                    });
                };
                image.onerror = () => {
                    URL.revokeObjectURL(objectUrl);
                    this.$emit("error", "That file could not be decoded as an image.");
                };
                image.src = objectUrl;
            },
            onCropImageLoad() {
                this.measureStage();
                this.resetSelection();
            },
            measureStage() {
                const image = this.$refs.cropImage;
                if (!image) return;
                this.stage = { w: image.clientWidth, h: image.clientHeight };
            },
            resetSelection() {
                this.measureStage();
                if (!this.stage.w || !this.stage.h) return;
                const side = Math.min(this.stage.w, this.stage.h);
                this.crop = {
                    x: (this.stage.w - side) / 2,
                    y: (this.stage.h - side) / 2,
                    w: side,
                    h: side
                };
            },
            stagePoint(event) {
                const bounds = this.$refs.cropStage.getBoundingClientRect();
                return {
                    x: Math.max(0, Math.min(this.stage.w, event.clientX - bounds.left)),
                    y: Math.max(0, Math.min(this.stage.h, event.clientY - bounds.top))
                };
            },
            beginSelection(event) {
                this.measureStage();
                const point = this.stagePoint(event);
                this.mode = "draw";
                this.pointerId = event.pointerId;
                this.originX = point.x;
                this.originY = point.y;
                this.crop = { x: point.x, y: point.y, w: 0, h: 0 };
                this.$refs.cropStage.setPointerCapture(event.pointerId);
            },
            grabSelection(event, mode) {
                this.measureStage();
                const point = this.stagePoint(event);
                this.mode = mode;
                this.pointerId = event.pointerId;
                this.originX = point.x;
                this.originY = point.y;
                this.startCrop = Object.assign({}, this.crop);
                this.$refs.cropStage.setPointerCapture(event.pointerId);
            },
            dragSelection(event) {
                if (!this.mode || event.pointerId !== this.pointerId) return;
                const point = this.stagePoint(event);
                if (this.mode === "draw") {
                    this.crop = {
                        x: Math.min(this.originX, point.x),
                        y: Math.min(this.originY, point.y),
                        w: Math.abs(point.x - this.originX),
                        h: Math.abs(point.y - this.originY)
                    };
                    return;
                }
                const start = this.startCrop;
                if (!start) return;
                if (this.mode === "move") {
                    this.crop = {
                        x: Math.max(0, Math.min(this.stage.w - start.w, start.x + (point.x - this.originX))),
                        y: Math.max(0, Math.min(this.stage.h - start.h, start.y + (point.y - this.originY))),
                        w: start.w,
                        h: start.h
                    };
                    return;
                }
                const left = this.mode.includes("w") ? point.x : start.x;
                const top = this.mode.includes("n") ? point.y : start.y;
                const right = this.mode.includes("e") ? point.x : start.x + start.w;
                const bottom = this.mode.includes("s") ? point.y : start.y + start.h;
                this.crop = {
                    x: Math.min(left, right),
                    y: Math.min(top, bottom),
                    w: Math.abs(right - left),
                    h: Math.abs(bottom - top)
                };
            },
            endSelection(event) {
                if (event.pointerId !== this.pointerId) return;
                this.mode = "";
                this.pointerId = null;
                this.startCrop = null;
                if (this.crop.w < 16 || this.crop.h < 16) {
                    this.resetSelection();
                }
            },
            sourceRect() {
                if (!this.image || !this.stage.w || !this.stage.h || this.crop.w < 16) return null;
                const scaleX = this.image.naturalWidth / this.stage.w;
                const scaleY = this.image.naturalHeight / this.stage.h;
                return {
                    x: Math.round(this.crop.x * scaleX),
                    y: Math.round(this.crop.y * scaleY),
                    w: Math.max(1, Math.round(this.crop.w * scaleX)),
                    h: Math.max(1, Math.round(this.crop.h * scaleY))
                };
            },
            async save() {
                const source = this.sourceRect();
                if (this.saving || !source) return;
                this.saving = true;
                this.error = "";
                const target = this.target;
                try {
                    const spec = target === "badge"
                        ? { ratio: 2, maxW: 192, url: "/account/badge-icon", field: "custom_badge_icon", fail: "The picture could not be uploaded." }
                        : target === "clan"
                        ? { ratio: 2, maxW: 480, url: "/account/clan-flag", field: "flag", fail: "The picture could not be uploaded." }
                        : (target === "banner"
                            ? { ratio: 4, maxW: 1600, url: "/account/banner", field: "custom_banner", fail: "The banner could not be uploaded." }
                            : { ratio: 0, maxW: 512, url: "/account/avatar", field: null, fail: "The avatar could not be saved." });

                    let sx = source.x, sy = source.y, sw = source.w, sh = source.h;
                    if (spec.ratio > 0) {
                        sw = Math.min(source.w, source.h * spec.ratio);
                        sh = Math.max(1, Math.round(sw / spec.ratio));
                        sx = source.x + (source.w - sw) / 2;
                        sy = source.y + (source.h - sh) / 2;
                    }
                    const longest = spec.ratio > 0 ? sw : Math.max(sw, sh);
                    const factor = longest > spec.maxW ? spec.maxW / longest : 1;
                    const canvas = document.createElement("canvas");
                    canvas.width = Math.max(1, Math.round(sw * factor));
                    canvas.height = Math.max(1, Math.round(sh * factor));
                    const ctx = canvas.getContext("2d");
                    ctx.imageSmoothingEnabled = true;
                    ctx.imageSmoothingQuality = "high";
                    ctx.drawImage(this.image, sx, sy, sw, sh, 0, 0, canvas.width, canvas.height);

                    const blob = await new Promise((resolve, reject) => {
                        canvas.toBlob(value => value ? resolve(value)
                            : reject(new Error("Could not prepare the image.")), "image/png");
                    });
                    if (target === "avatar" && blob.size > 4 * 1024 * 1024) {
                        throw new Error("The cropped image is too large. Try another photo.");
                    }

                    const response = await fetch(spec.url, {
                        method: "POST",
                        headers: { "Accept": "application/json", "Content-Type": "image/png" },
                        credentials: "same-origin",
                        body: blob
                    });
                    let answer = null;
                    try { answer = await response.json(); } catch (ignored) {}
                    if (!response.ok) {
                        throw new Error((answer && (answer.status || answer.error_description)) || spec.fail);
                    }

                    this.$emit("saved", { target: target, path: spec.field && answer ? answer[spec.field] : null });
                    // close() does nothing while a picture is being saved.
                    this.saving = false;
                    this.close();
                } catch (e) {
                    this.error = e.message || "The image could not be saved.";
                } finally {
                    this.saving = false;
                }
            },
            close() {
                if (this.saving) return;
                this.openState = false;
                this.image = null;
                this.mode = "";
                this.pointerId = null;
                this.crop = { x: 0, y: 0, w: 0, h: 0 };
                this.target = "avatar";
                if (this.objectUrl) {
                    URL.revokeObjectURL(this.objectUrl);
                    this.objectUrl = "";
                }
            }
        },
        mounted() {
            this.onEditorKey = event => {
                if (event.key === "Escape" && this.openState) this.close();
            };
            this.onEditorResize = () => {
                if (this.openState) this.resetSelection();
            };
            document.addEventListener("keydown", this.onEditorKey);
            window.addEventListener("resize", this.onEditorResize);
        },
        beforeUnmount() {
            document.removeEventListener("keydown", this.onEditorKey);
            window.removeEventListener("resize", this.onEditorResize);
            if (this.objectUrl) URL.revokeObjectURL(this.objectUrl);
        }
    });
</script>
