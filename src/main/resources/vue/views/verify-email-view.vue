<template id="verify-email-view">
    <div class="page">
        <site-nav></site-nav>

        <koneko-slot name="page.top"></koneko-slot>

        <section class="card card-narrow">
            <h2>Confirm your email address</h2>

            <p class="muted" v-if="checking">Checking the link...</p>

            <template v-else-if="error">
                <p class="error">{{ error }}</p>
                <p><a class="button" href="/login">Log in</a></p>
            </template>

            <template v-else>
                <p>Your email address is confirmed. You can log in to the game now.</p>
                <p><a class="button" href="/connect">How to connect</a></p>
            </template>
        </section>

        <koneko-slot name="page.bottom"></koneko-slot>

        <site-footer></site-footer>
    </div>
</template>

<script>
    app.component("verify-email-view", {
        template: "#verify-email-view",
        data: () => ({
            checking: true,
            error: ""
        }),
        async created() {
            this.setTitle("Confirm your email address");

            try {
                const response = await fetch(this.apiBase() + "/users/verify-email", {
                    method: "POST",
                    headers: { "Content-Type": "application/json" },
                    credentials: "omit",
                    body: JSON.stringify({ token: new URLSearchParams(window.location.search).get("token") || "" })
                });

                if (!response.ok) {
                    const body = await response.json().catch(() => ({}));
                    this.error = body.status || "The address could not be confirmed.";
                }
            } catch (e) {
                this.error = "The server could not be reached.";
            } finally {
                this.checking = false;
            }
        }
    });
</script>
