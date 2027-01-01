<template id="rich-editor">
    <div class="rich-editor">
        <div class="rich-toolbar" role="toolbar" :aria-label="label + ': tools'">
            <template v-if="!plain">
                <select-box><select :value="block" aria-label="Style" @change="setBlock($event.target.value)">
                    <option v-for="(name, tag) in styles" :key="tag" :value="tag">{{ name }}</option>
                </select></select-box>

                <!-- mousedown is swallowed so the text keeps its selection while a button is pressed. -->
                <button type="button" v-for="tool in tools" :key="tool.id" :title="tool.label" :aria-label="tool.label"
                    :aria-pressed="tool.state ? String(!!active[tool.id]) : null" :class="{ 'is-on': active[tool.id] }"
                    @mousedown.prevent @click="use(tool)"><i :class="tool.icon" aria-hidden="true"></i></button>

                <label class="button button-small button-ghost picture-field-button" :class="{ 'is-busy': uploading }">
                    <i class="fas fa-image" aria-hidden="true"></i> {{ uploading ? "Uploading..." : "Picture" }}
                    <input class="visually-hidden" type="file" accept="image/png,image/jpeg,image/webp,image/gif" multiple
                        :disabled="uploading" @change="choose">
                </label>
            </template>

            <button type="button" class="button button-small button-ghost rich-switch" @click="toggle">
                {{ plain ? "Back to the editor" : "Edit as Markdown" }}</button>
        </div>

        <div class="rich-extra" v-if="link !== null">
            <input class="filter-input" ref="link" v-model.trim="link" aria-label="Address of the link"
                placeholder="https://... or /wiki/Rules" @keydown.esc.stop="link = null"
                @keydown.enter.prevent="applyLink">
            <button class="button button-small" type="button" @click="applyLink">Set link</button>
            <button class="button button-small button-ghost" type="button" @click="removeLink">No link</button>
        </div>

        <div class="rich-extra" v-if="picture && !plain">
            <input class="filter-input" :value="picture.alt" aria-label="What the picture shows"
                placeholder="What the picture shows, for people who cannot see it" @input="describe($event.target.value)"
                @keydown.enter.prevent>
            <button class="button button-small button-ghost" type="button" @click="removePicture">Remove picture</button>
        </div>

        <p class="error small" v-if="error" role="alert">{{ error }}</p>

        <textarea class="rich-plain" v-if="plain" :value="modelValue" rows="18" :aria-label="label + ' as Markdown'"
            @input="send($event.target.value)"></textarea>

        <div class="rich-page doc-body" v-show="!plain" ref="page" contenteditable="true" role="textbox" aria-multiline="true"
            :aria-label="label" spellcheck="true" @input="changed" @click="clicked" @keydown="key" @paste="paste"
            @dragover="dragged" @drop="dropped"></div>
    </div>
</template>

<script>
    /**
     * A text editor for the documents of the site. They are stored as Markdown, because the game reads them too: the
     * server's own renderer fills the page, and toMarkdown() turns the page back, writing only what that renderer knows.
     */
    app.component("rich-editor", {
        template: "#rich-editor",
        props: {
            modelValue: { type: String, default: "" },
            label: { type: String, default: "Text" }
        },
        emits: ["update:modelValue"],
        data: () => ({
            plain: false, error: "", uploading: false, block: "p", active: {}, link: null, picture: null,
            styles: { p: "Text", h2: "Heading", h3: "Small heading", h4: "Smallest heading", blockquote: "Quote", pre: "Code block" },
            tools: [
                { id: "bold", label: "Bold (Ctrl+B)", icon: "fas fa-bold", state: true },
                { id: "italic", label: "Italic (Ctrl+I)", icon: "fas fa-italic", state: true },
                { id: "link", label: "Link (Ctrl+K)", icon: "fas fa-link", state: true },
                { id: "insertUnorderedList", label: "List", icon: "fas fa-list-ul", state: true },
                { id: "insertOrderedList", label: "Numbered list", icon: "fas fa-list-ol", state: true },
                { id: "insertHorizontalRule", label: "Line", icon: "fas fa-minus" },
                { id: "undo", label: "Undo", icon: "fas fa-undo" },
                { id: "redo", label: "Redo", icon: "fas fa-redo" }
            ]
        }),
        watch: {
            modelValue(value) {
                if (value !== this.sent && !this.plain) this.fill();
            }
        },
        methods: {
            async render(markdown) {
                return markdown.trim()
                    ? (await this.session("POST", "/admin/api/content/preview", { markdown: markdown })).html : "";
            },
            async fill() {
                this.sent = this.modelValue;

                try {
                    this.$refs.page.innerHTML = await this.render(this.modelValue);
                    this.error = "";
                    this.tidy();
                } catch (e) {
                    // An empty page would look like an empty document, and saving it would make it one.
                    this.error = e.message;
                    this.plain = true;
                }
            },
            async toggle() {
                this.plain = !this.plain;
                this.link = null;
                this.picture = null;
                this.range = null;
                this.active = {};
                this.block = "p";

                if (!this.plain) await this.fill();
            },
            send(markdown) {
                this.sent = markdown;
                this.$emit("update:modelValue", markdown);
            },
            changed() {
                this.tidy();
                this.send(this.toMarkdown(this.$refs.page));
            },
            /** There is always a line to go on writing in, also after a picture, a table or code. */
            tidy() {
                const page = this.$refs.page;

                if (!page.lastElementChild || page.lastElementChild.tagName !== "P") {
                    page.insertAdjacentHTML("beforeend", "<p><br></p>");
                }

                if (this.picture && !page.contains(this.picture)) this.picture = null;
            },

            // ----- writing

            /** Puts the cursor back where it was in the text. */
            restore() {
                const page = this.$refs.page;

                page.focus();

                const selection = window.getSelection();

                selection.removeAllRanges();

                if (this.range && page.contains(this.range.commonAncestorContainer)) {
                    selection.addRange(this.range);
                } else {
                    selection.selectAllChildren(page);
                    selection.collapseToEnd();
                }
            },
            // shortcut: execCommand is marked as old, but every browser has it and nothing replaces it. A library is the
            // next step when one of them drops it.
            command(name, value) {
                this.restore();
                document.execCommand(name, false, value);
                this.changed();
                this.look();
            },
            use(tool) {
                if (tool.id === "link") return this.askLink();

                this.command(tool.id);
            },
            setBlock(tag) {
                this.command("formatBlock", "<" + tag + ">");
            },
            /** Reads from the selection what the buttons have to show. */
            look() {
                const page = this.$refs.page;
                const selection = window.getSelection();

                if (!page || !selection.rangeCount || !page.contains(selection.anchorNode)) return;

                this.range = selection.getRangeAt(0).cloneRange();

                const tag = String(document.queryCommandValue("formatBlock")).toLowerCase();
                const active = { link: !!this.linkAt() };

                this.block = this.styles[tag] ? tag : tag === "h1" ? "h2" : "p";
                this.tools.filter(tool => tool.state && tool.id !== "link")
                    .forEach(tool => { active[tool.id] = document.queryCommandState(tool.id); });
                // A heading is bold by itself.
                if (/^h/.test(tag)) active.bold = false;
                this.active = active;
            },
            key(event) {
                const command = (event.ctrlKey || event.metaKey) && !event.altKey;

                if (command && event.key.toLowerCase() === "k") {
                    event.preventDefault();
                    this.askLink();
                } else if (event.key === "Enter" && this.block === "pre") {
                    // A new line of code, not a new block.
                    event.preventDefault();
                    document.execCommand("insertLineBreak");
                }
            },
            clicked(event) {
                // A link in the editor is text to edit, not a way out of it.
                if (event.target.closest("a")) event.preventDefault();

                this.picture = event.target.tagName === "IMG" ? Vue.markRaw(event.target) : null;
            },

            // ----- links

            linkAt() {
                const node = this.range && this.range.startContainer;
                const element = node && (node.nodeType === 1 ? node : node.parentElement);

                return element && element.closest(".rich-page a");
            },
            askLink() {
                const current = this.linkAt();

                this.link = current ? current.getAttribute("href") : "";
                this.$nextTick(() => this.$refs.link.focus());
            },
            applyLink() {
                const address = /^(https?:\/\/|\/|#|mailto:)/.test(this.link) ? this.link : "https://" + this.link;

                if (!this.link) return this.removeLink();

                this.link = null;
                this.selectLink();

                if (window.getSelection().isCollapsed) {
                    this.command("insertHTML", "<a href=\"" + this.escape(address) + "\">" + this.escape(address) + "</a>");
                } else {
                    this.command("createLink", address);
                }
            },
            removeLink() {
                this.link = null;
                this.selectLink();
                this.command("unlink");
            },
            /** With the cursor inside a link, the whole link is meant. */
            selectLink() {
                const current = this.linkAt();

                this.restore();

                if (current && this.range.collapsed) {
                    window.getSelection().selectAllChildren(current);
                    this.range = window.getSelection().getRangeAt(0).cloneRange();
                }
            },
            escape(text) {
                return text.replace(/&/g, "&amp;").replace(/</g, "&lt;").replace(/"/g, "&quot;");
            },

            // ----- pictures

            choose(event) {
                const files = Array.from(event.target.files);

                event.target.value = "";

                return this.upload(files);
            },
            async upload(files) {
                this.error = "";
                this.uploading = true;

                try {
                    for (const file of files.filter(entry => entry.type.startsWith("image/"))) {
                        const answer = await this.sendFile("/admin/api/site/picture", file);
                        // The game shows these texts too, and needs the whole address. Pictures without https are not shown.
                        const address = (window.location.protocol === "https:" ? window.location.origin : "") + answer.url;
                        const name = file.name.replace(/\.\w+$/, "").replace(/[-_]+/g, " ");

                        this.command("insertHTML", "<p><img src=\"" + this.escape(address) + "\" alt=\"" + this.escape(name)
                            + "\"></p><p><br></p>");
                    }
                } catch (e) {
                    this.error = e.message;
                } finally {
                    this.uploading = false;
                }
            },
            describe(text) {
                this.picture.alt = text;
                this.changed();
            },
            removePicture() {
                this.picture.remove();
                this.picture = null;
                this.changed();
            },
            async paste(event) {
                const data = event.clipboardData;
                const html = data.getData("text/html");

                event.preventDefault();
                this.look();

                if (data.files.length && !html) return this.upload(Array.from(data.files));

                if (!html || this.block === "pre") return this.command("insertText", data.getData("text/plain"));

                // Through Markdown and back: what other programs bring along stays outside, and what is left is safe.
                try {
                    const page = new DOMParser().parseFromString(html, "text/html").body;
                    // The line breaks between the blocks would become empty paragraphs.
                    const clean = (await this.render(this.toMarkdown(page))).replace(/>\n+</g, "><").trim();
                    const single = clean.match(/^<p>((?:(?!<\/?p>)[\s\S])*)<\/p>$/);

                    this.command("insertHTML", single ? single[1] : clean);
                } catch (e) {
                    this.error = e.message;
                }
            },
            dragged(event) {
                if (Array.from(event.dataTransfer.types).includes("Files")) event.preventDefault();
            },
            dropped(event) {
                if (!event.dataTransfer.files.length) return;

                event.preventDefault();

                // Firefox has the first, the others have the second.
                const place = document.caretPositionFromPoint && document.caretPositionFromPoint(event.clientX, event.clientY);
                const range = place ? document.createRange() : document.caretRangeFromPoint(event.clientX, event.clientY);

                if (place) range.setStart(place.offsetNode, place.offset);

                this.range = range;

                return this.upload(Array.from(event.dataTransfer.files));
            },

            // ----- page to Markdown

            toMarkdown(root) {
                const BLOCKS = "address,article,aside,blockquote,dd,div,dl,dt,figure,footer,form,h1,h2,h3,h4,h5,h6,header,hr,"
                    + "li,main,nav,ol,p,pre,section,table,ul";
                const out = [];
                const oneLine = nodes => this.inline(nodes).replace(/\s*\n\s*/g, " ").trim();

                const walk = parent => {
                    let run = [];
                    const flush = () => {
                        this.inline(run).split("\n").map(line => line.trim()).filter(line => line).forEach(line => out.push(line));
                        run = [];
                    };

                    Array.from(parent.childNodes).forEach(node => {
                        if (node.nodeType !== 1 || !(node.matches(BLOCKS) || node.querySelector(BLOCKS))) {
                            run.push(node);
                            return;
                        }

                        flush();
                        block(node);
                    });
                    flush();
                };

                const items = (list, lines) => {
                    Array.from(list.children).forEach(item => {
                        const nested = Array.from(item.querySelectorAll("ul, ol"))
                            .filter(inner => inner.parentElement.closest("li, ul, ol") === item);
                        const text = item.matches("ul, ol") ? "" : oneLine(Array.from(item.childNodes)
                            .filter(node => !nested.some(inner => node.contains(inner))));

                        if (text) lines.push(text);
                        // The renderer knows one level, so a list inside a list becomes part of it.
                        (item.matches("ul, ol") ? [item] : nested).forEach(inner => items(inner, lines));
                    });

                    return lines;
                };

                const block = element => {
                    const tag = element.tagName;

                    if (/^H[1-6]$/.test(tag)) {
                        const text = oneLine([element]);

                        if (text) {
                            out.push("#".repeat(Math.min(4, Number(tag[1]))) + " " + text
                                + (/^[\w-]+$/.test(element.id) ? " {id=" + element.id + "}" : ""));
                        }
                    } else if (tag === "HR") {
                        out.push("---");
                    } else if (tag === "PRE") {
                        const copy = element.cloneNode(true);

                        copy.querySelectorAll("br").forEach(line => line.replaceWith("\n"));
                        out.push("```\n" + copy.textContent.replace(/\n$/, "") + "\n```");
                    } else if (tag === "UL" || tag === "OL") {
                        const lines = items(element, []);

                        if (lines.length) {
                            out.push(lines.map((line, index) => (tag === "OL" ? index + 1 + ". " : "- ") + line).join("\n"));
                        }
                    } else if (tag === "BLOCKQUOTE") {
                        const start = out.length;

                        walk(element);
                        out.splice(start, out.length, ...out.slice(start).map(text => text.replace(/^/gm, "> ")));
                    } else if (tag === "TABLE") {
                        const rows = Array.from(element.rows).map(row => "| " + Array.from(row.cells)
                            .map(cell => oneLine([cell]).replace(/\|/g, "/")).join(" | ") + " |");

                        if (rows.length) {
                            rows.splice(1, 0, "|" + " --- |".repeat(element.rows[0].cells.length));
                            out.push(rows.join("\n"));
                        }
                    } else {
                        walk(element);
                    }
                };

                walk(root);

                return out.join("\n\n");
            },
            /** One run of text with its marks. A line break comes out as a new line. */
            inline(nodes) {
                const pieces = [];

                const read = (node, marks) => {
                    if (node.nodeType === 3) {
                        const last = pieces[pieces.length - 1];
                        const text = node.data.replace(/[\s\u00a0]+/g, " ").replace(/\u200b/g, "");

                        if (last && !last.raw && ["bold", "italic", "code", "href"].every(name => last[name] === marks[name])) {
                            last.text += text;
                        } else {
                            pieces.push(Object.assign({ text: text }, marks));
                        }
                        return;
                    }

                    if (node.nodeType !== 1 || node.matches("script, style, meta, link, title, template")) return;

                    if (node.tagName === "BR") {
                        pieces.push({ raw: true, text: "\n" });
                        return;
                    }

                    if (node.tagName === "IMG") {
                        const source = this.address(node.getAttribute("src"));

                        if (/^(https:\/\/|\/)/.test(source)) {
                            pieces.push({ raw: true, text: "![" + node.alt.replace(/[[\]\n]/g, " ") + "](" + source + ")" });
                        }
                        return;
                    }

                    const next = Object.assign({}, marks);
                    const weight = node.style.fontWeight;
                    const href = node.tagName === "A" ? this.address(node.getAttribute("href")) : "";

                    // Other programs write bold as a style, and some wrap everything in a <b> that is not bold.
                    if (weight) next.bold = weight === "bold" || Number(weight) >= 600;
                    else if (node.matches("b, strong")) next.bold = true;

                    if (node.style.fontStyle) next.italic = node.style.fontStyle === "italic";
                    else if (node.matches("i, em")) next.italic = true;

                    if (node.matches("code, kbd, samp")) next.code = true;
                    if (/^(https?:\/\/|\/|#|mailto:)/.test(href)) next.href = href;

                    node.childNodes.forEach(child => read(child, next));
                };

                nodes.forEach(node => read(node, { bold: false, italic: false, code: false, href: "" }));

                const marked = pieces.map((piece, index) => {
                    if (piece.raw) return piece.text;

                    const [, before, text, after] = piece.text.match(/^(\s*)([\s\S]*?)(\s*)$/);

                    if (!text) return piece.text;

                    const previous = before || !index ? " " : pieces[index - 1].text.slice(-1);
                    const following = after || index + 1 >= pieces.length ? " " : pieces[index + 1].text.slice(0, 1);
                    let result = piece.code ? "`" + text.replace(/`/g, "'") + "`" : text;

                    if (piece.bold) result = "**" + result + "**";
                    // The renderer leaves stars inside a word alone, so that 2*3*4 stays what it is.
                    if (piece.italic && (piece.href || !/\w/.test(previous) && !/\w/.test(following))) result = "*" + result + "*";

                    return before + result + after;
                });
                let line = "";

                // A link goes around everything in it, however many marks there are inside.
                for (let index = 0; index < pieces.length;) {
                    const href = pieces[index].href;
                    let text = marked[index++];

                    while (href && index < pieces.length && pieces[index].href === href) text += marked[index++];

                    line += href && text.trim()
                        ? text.replace(/^(\s*)([\s\S]*?)(\s*)$/, (all, before, label, after) => before + "["
                            + label.replace(/\[/g, "(").replace(/]/g, ")") + "](" + href + ")" + after)
                        : text;
                }

                return line;
            },
            /** An address the way the renderer takes it: without spaces and round brackets. */
            address(value) {
                return String(value || "").trim().replace(/\s/g, "%20").replace(/\(/g, "%28").replace(/\)/g, "%29");
            }
        },
        mounted() {
            document.execCommand("defaultParagraphSeparator", false, "p");
            document.addEventListener("selectionchange", this.look);
            this.fill();
        },
        unmounted() {
            document.removeEventListener("selectionchange", this.look);
        }
    });
</script>
