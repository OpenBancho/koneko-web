<template id="site-dialogs">
    <dialog class="ask" ref="dialog" @cancel.prevent="answer(null)" @click.self="answer(null)" aria-labelledby="ask-title">
        <form class="ask-box" v-if="question" @submit.prevent="answer(question.input ? text : true)">
            <span class="ask-icon" :class="{ 'is-danger': question.danger }" aria-hidden="true"><i
                :class="question.danger ? 'fas fa-exclamation-triangle' : 'fas fa-question-circle'"></i></span>
            <div class="ask-text">
                <h2 id="ask-title">{{ question.title }}</h2>
                <p v-if="question.text">{{ question.text }}</p>
                <label v-if="question.input">{{ question.input }}
                    <input class="filter-input" ref="input" v-model.trim="text" :required="!question.optional" maxlength="200"></label>
            </div>
            <div class="ask-actions">
                <button class="button button-ghost" type="button" @click="answer(null)">Cancel</button>
                <button class="button" ref="confirm" type="submit" :class="{ 'button-danger': question.danger }">{{ question.confirm || "Continue" }}</button>
            </div>
        </form>
    </dialog>

    <div class="toasts" role="status" aria-live="polite">
        <div class="toast" v-for="toast in toasts" :key="toast.id" :class="'is-' + toast.kind">
            <i :class="toast.kind === 'error' ? 'fas fa-exclamation-circle' : 'fas fa-check-circle'" aria-hidden="true"></i>
            <span>{{ toast.text }}</span>
            <button type="button" aria-label="Close" @click="drop(toast.id)"><i class="fas fa-times" aria-hidden="true"></i></button>
        </div>
    </div>
</template>

<script>
    /**
     * The questions and short messages of the site, in place of the browser's own windows. Every page reaches them as
     * this.ask({ title, text, confirm, danger, input }) and this.toast(text, "error").
     */
    app.component("site-dialogs", {
        template: "#site-dialogs",
        data: () => ({ question: null, text: "", toasts: [], next: 1 }),
        methods: {
            ask(question) {
                this.answer(null);
                this.question = question;
                this.text = "";

                return new Promise(resolve => {
                    this.resolve = resolve;
                    this.$nextTick(() => {
                        this.$refs.dialog.showModal();
                        (this.$refs.input || this.$refs.confirm).focus();
                    });
                });
            },
            answer(value) {
                const resolve = this.resolve;

                this.resolve = null;
                if (this.$refs.dialog.open) this.$refs.dialog.close();
                this.question = null;
                if (resolve) resolve(value);
            },
            toast(text, kind) {
                const id = this.next++;

                this.toasts = this.toasts.slice(-2).concat({ id, text, kind: kind || "good" });
                setTimeout(() => this.drop(id), kind === "error" ? 9000 : 4500);
            },
            drop(id) {
                this.toasts = this.toasts.filter(toast => toast.id !== id);
            }
        },
        mounted() {
            koneko.dialogs = this;
        }
    });
</script>
