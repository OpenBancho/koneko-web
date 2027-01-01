<template id="select-box">
    <span class="select-box" :class="{ 'is-open': open }">
        <span class="select-box-native" ref="native"><slot></slot></span>

        <button class="select-box-button" ref="button" type="button" role="combobox" aria-haspopup="listbox" :id="id"
            :aria-expanded="open ? 'true' : 'false'" :aria-controls="id + '-list'" :aria-label="label" :disabled="disabled"
            :aria-activedescendant="open && !searchable ? optionId(active) : null" @click.prevent="toggle" @keydown="onKey">
            <span v-if="current.flag" class="select-box-flag" :class="current.flag" aria-hidden="true"></span>
            <span class="select-box-text">{{ current.text || placeholder }}</span>
            <i class="fas fa-chevron-down" aria-hidden="true"></i>
        </button>

        <span class="select-box-list" ref="list" popover="manual" @click.prevent>
            <input class="select-box-search" v-if="searchable" ref="search" type="text" v-model="query" placeholder="Search"
                aria-label="Search" autocomplete="off" role="combobox" aria-expanded="true" :aria-controls="id + '-list'"
                :aria-activedescendant="optionId(active)" @click.stop @change.stop @input.stop="activate(0)" @keydown="onKey">

            <span class="select-box-options" ref="options" role="listbox" :id="id + '-list'" :aria-label="label">
                <template v-for="(option, index) in shown" :key="option.index">
                    <span class="select-box-group" v-if="option.group && option.group !== (shown[index - 1] || {}).group">{{ option.group }}</span>
                    <span class="select-box-option" role="option" :id="optionId(index)"
                        :class="{ 'is-active': index === active, 'is-disabled': option.disabled }"
                        :aria-selected="option.index === current.index ? 'true' : 'false'" :aria-disabled="option.disabled ? 'true' : null"
                        @pointermove="active = index" @click.prevent.stop="choose(option)">
                        <span v-if="option.flag" class="select-box-flag" :class="option.flag" aria-hidden="true"></span>
                        <span class="select-box-text">{{ option.text }}</span>
                        <i class="fas fa-check" v-if="option.index === current.index" aria-hidden="true"></i>
                    </span>
                </template>
                <span class="select-box-empty" v-if="!shown.length">Nothing found</span>
            </span>
        </span>
    </span>
</template>

<script>
    /**
     * The dropdown of the site. It goes around a normal select, which keeps the value, the options and the v-model:
     *
     *     <select-box><select v-model="sort" @change="load">...</select></select-box>
     *
     * The select itself is hidden; what is picked here is set on it, followed by the change event a browser would send. An
     * option can show a flag with data-flag="fi fi-se", and a long list can be searched.
     */
    app.component("select-box", {
        template: "#select-box",
        props: { placeholder: { type: String, default: "Choose" } },
        data: () => ({ open: false, active: 0, query: "", options: [], current: {}, disabled: false, label: null, id: "" }),
        computed: {
            searchable() {
                return this.options.length > 12;
            },
            shown() {
                const query = this.query.trim().toLowerCase();

                return this.options.filter(option => !query || option.text.toLowerCase().includes(query));
            }
        },
        methods: {
            select() {
                return this.$refs.native && this.$refs.native.querySelector("select");
            },
            optionId(index) {
                return this.shown[index] ? this.id + "-" + this.shown[index].index : null;
            },
            read(option) {
                return {
                    index: option.index,
                    text: option.label.replace(/\s+/g, " ").trim(),
                    flag: option.dataset.flag || "",
                    disabled: option.disabled,
                    group: option.parentElement.tagName === "OPTGROUP" ? option.parentElement.label : ""
                };
            },
            /** Takes over what the page changed. Only what differs is written, because every write renders again. */
            sync() {
                const select = this.select();

                if (!select) return;

                const option = select.options[select.selectedIndex];
                const current = option ? this.read(option) : {};

                if (JSON.stringify(current) !== JSON.stringify(this.current)) this.current = current;
                if (this.disabled !== select.disabled) this.disabled = select.disabled;
            },
            toggle() {
                if (this.open) this.close(); else this.show();
            },
            show() {
                const select = this.select();

                if (!select || select.disabled) return;

                this.options = Array.from(select.options).filter(option => !option.hidden).map(this.read);
                this.query = "";
                this.active = Math.max(0, this.options.findIndex(option => option.index === select.selectedIndex));
                this.open = true;
                this.$refs.list.showPopover();
                this.place();
                this.$nextTick(() => {
                    this.place();
                    this.reveal();
                    // Safari does not focus a button that is clicked, and the keys are heard there.
                    if (!this.searchable) this.$refs.button.focus({ preventScroll: true });
                    else if (window.matchMedia("(hover: hover)").matches) this.$refs.search.focus();
                });
                document.addEventListener("pointerdown", this.onOutside, true);
                window.addEventListener("scroll", this.onScroll, true);
                window.addEventListener("resize", this.close);
            },
            close(event) {
                if (!this.open) return;

                this.open = false;
                if (this.$refs.list && this.$refs.list.matches(":popover-open")) this.$refs.list.hidePopover();
                document.removeEventListener("pointerdown", this.onOutside, true);
                window.removeEventListener("scroll", this.onScroll, true);
                window.removeEventListener("resize", this.close);
            },
            /** Under the button, or above it when there is more room. */
            place() {
                const box = this.$refs.button.getBoundingClientRect();
                const list = this.$refs.list;
                const below = window.innerHeight - box.bottom - 16;
                const up = below < 220 && box.top > below;
                const width = Math.min(Math.max(box.width, 180), window.innerWidth - 16);

                list.style.minWidth = width + "px";
                list.style.maxHeight = Math.min(360, up ? box.top - 16 : below) + "px";
                list.style.left = Math.max(8, Math.min(box.left, window.innerWidth - Math.max(width, list.offsetWidth) - 8)) + "px";
                list.style.top = up ? "auto" : box.bottom + 6 + "px";
                list.style.bottom = up ? window.innerHeight - box.top + 6 + "px" : "auto";
            },
            activate(index) {
                this.active = Math.max(0, Math.min(this.shown.length - 1, index));
                this.$nextTick(this.reveal);
            },
            reveal() {
                const option = this.$refs.options && this.$refs.options.querySelector(".is-active");

                if (option) option.scrollIntoView({ block: "nearest" });
            },
            choose(option) {
                const select = this.select();

                if (!option || option.disabled || !select) return;

                this.close();
                this.$refs.button.focus();

                if (select.selectedIndex !== option.index) {
                    select.selectedIndex = option.index;
                    select.dispatchEvent(new Event("change", { bubbles: true }));
                    this.sync();
                }
            },
            onKey(event) {
                const step = { ArrowDown: 1, ArrowUp: -1, PageDown: 8, PageUp: -8 }[event.key];

                if (!this.open) {
                    if (event.key === "ArrowDown" || event.key === "ArrowUp") {
                        event.preventDefault();
                        this.show();
                    }

                    return;
                }

                if (step) {
                    event.preventDefault();
                    this.activate(this.active + step);
                } else if (event.key === "Enter" || (event.key === " " && !this.searchable)) {
                    event.preventDefault();
                    this.choose(this.shown[this.active]);
                } else if (event.key === "Escape") {
                    event.preventDefault();
                    event.stopPropagation();
                    this.close();
                    this.$refs.button.focus();
                } else if (event.key === "Tab") {
                    this.close();
                } else if (event.key.length === 1 && !this.searchable) {
                    // A letter goes to the next option that starts with it, as in a browser's own list.
                    const from = this.shown.slice(this.active + 1).concat(this.shown.slice(0, this.active + 1));
                    const next = from.find(option => option.text.toLowerCase().startsWith(event.key.toLowerCase()));

                    if (next) this.activate(this.shown.indexOf(next));
                }
            },
            onOutside(event) {
                if (!this.$el.contains(event.target)) this.close();
            },
            onScroll(event) {
                if (!this.$refs.list.contains(event.target)) this.place();
            }
        },
        created() {
            this.id = "select-" + Vue.useId();
        },
        mounted() {
            const select = this.select();
            const field = this.$el.closest("label, .field");
            const name = field && (field.querySelector(".field-label") || Array.from(field.childNodes)
                .find(node => node.nodeType === 3 && node.textContent.trim()));

            // The label of the page names the select. What the reader operates is this button, so it says the same.
            this.label = (select && select.getAttribute("aria-label")) || (name && name.textContent.trim()) || null;
            if (select) {
                select.tabIndex = -1;
                select.addEventListener("change", this.sync);
            }
            this.sync();
        },
        updated() {
            this.sync();
        },
        beforeUnmount() {
            this.close();
        }
    });
</script>
