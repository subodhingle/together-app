const fragment = new URLSearchParams(location.hash.slice(1));
const query = new URLSearchParams(location.search);
const failed = [fragment, query].some(params => params.has("error") || params.has("error_code"));
if (location.hash || location.search) history.replaceState(null, "", location.pathname);
if (failed) {
  document.getElementById("message").textContent = "This email link could not be verified. Open the newest confirmation email and try again.";
} else if (fragment.get("type") === "recovery" && fragment.has("access_token")) {
  const form = document.getElementById("reset");
  const message = document.getElementById("message");
  const password = document.getElementById("password");
  const status = document.getElementById("status");
  const submit = form.querySelector("button");
  const token = fragment.get("access_token");
  message.textContent = "Choose a new password to sign in to Together.";
  form.hidden = false;
  form.addEventListener("submit", async event => {
    event.preventDefault();
    if (submit.disabled) return;
    submit.disabled = true;
    status.textContent = "Saving…";
    try {
      const response = await fetch("https://kxhmkvfcygingfodaoem.supabase.co/auth/v1/user", {
        method: "PUT",
        redirect: "error",
        credentials: "omit",
        headers: {
          "Content-Type": "application/json",
          apikey: "sb_publishable_pe9goLIzCwH2FITFcpUdBQ_EflwZ5HQ",
          Authorization: "Bearer " + token
        },
        body: JSON.stringify({password: password.value})
      });
      if (response.ok) {
        form.reset();
        form.hidden = true;
        message.textContent = "Password updated. Open Together and sign in with your new password.";
      } else if (response.status === 401 || response.status === 403) {
        status.textContent = "This reset session has expired. Request a new recovery email.";
      } else {
        const error = await response.json();
        status.textContent = error.msg || error.message || "The password could not be saved. Try another password.";
      }
    } catch {
      status.textContent = "Could not reach Together. Check your connection and try again.";
    } finally {
      submit.disabled = false;
    }
  });
}
