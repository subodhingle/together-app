import { createClient } from "https://esm.sh/@supabase/supabase-js@2.49.4";

Deno.serve(async (request) => {
  const secret = Deno.env.get("TOGETHER_CRON_SECRET");
  if (request.method !== "POST" || !secret || request.headers.get("x-together-cron") !== secret) {
    return new Response("Unauthorized", { status: 401 });
  }

  const client = createClient(Deno.env.get("SUPABASE_URL")!, Deno.env.get("SUPABASE_SERVICE_ROLE_KEY")!);
  const { data, error } = await client.rpc("expired_together_media");
  if (error) return new Response("Retention lookup failed", { status: 500 });
  let deleted = 0;
  for (const { path, event_id } of data ?? []) {
    const removal = await client.storage.from("together").remove([path]);
    if (removal.error) continue;
    const event = await client.from("events").delete().eq("id", event_id);
    if (!event.error) deleted++;
  }
  return Response.json({ deleted, attempted: data?.length ?? 0 });
});