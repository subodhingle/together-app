const fragment = new URLSearchParams(location.hash.slice(1));
const query = new URLSearchParams(location.search);
const failed = [fragment, query].some(params => params.has("error") || params.has("error_code"));
if (location.hash || location.search) history.replaceState(null, "", location.pathname);
if (failed) {
  document.getElementById("message").textContent = "This email link could not be verified. Open the newest confirmation email and try again.";
}
