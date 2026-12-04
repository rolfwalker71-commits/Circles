import { createSign } from "node:crypto";
import { readFileSync, statSync } from "node:fs";

/** Wakes the given devices; returns the tokens that no longer exist. */
export type Pusher = (tokens: string[], type?: "events" | "locate") => Promise<string[]>;

interface ServiceAccount {
  project_id: string;
  client_email: string;
  private_key: string;
  token_uri: string;
}

const base64url = (value: object) => Buffer.from(JSON.stringify(value)).toString("base64url");

/**
 * Firebase Cloud Messaging (HTTP v1). The message carries no names and no positions,
 * it only tells the app to fetch its events from this server, or to report its position to it.
 * Returns undefined if no key file is installed or it cannot be used; the server runs without push then.
 */
export function firebasePusher(keyFile: string): Pusher | undefined {
  if (!statSync(keyFile, { throwIfNoEntry: false })?.isFile()) return undefined;
  let account: ServiceAccount;
  try {
    account = JSON.parse(readFileSync(keyFile, "utf8")) as ServiceAccount;
    if (!account.project_id || !account.client_email || !account.private_key || !account.token_uri) {
      throw new Error("kein Dienstkonto-Schlüssel");
    }
  } catch (error) {
    console.error(`Firebase-Schlüssel ${keyFile} nicht nutzbar: ${(error as Error).message}`);
    return undefined;
  }
  let access: { token: string; expires: number } | undefined;

  async function accessToken(): Promise<string> {
    if (access && access.expires > Date.now() + 60_000) return access.token;
    const now = Math.floor(Date.now() / 1000);
    const unsigned = `${base64url({ alg: "RS256", typ: "JWT" })}.${base64url({
      iss: account.client_email,
      scope: "https://www.googleapis.com/auth/firebase.messaging",
      aud: account.token_uri,
      iat: now,
      exp: now + 3600,
    })}`;
    const signature = createSign("RSA-SHA256").update(unsigned).sign(account.private_key, "base64url");
    const response = await fetch(account.token_uri, {
      method: "POST",
      body: new URLSearchParams({
        grant_type: "urn:ietf:params:oauth:grant-type:jwt-bearer",
        assertion: `${unsigned}.${signature}`,
      }),
      signal: AbortSignal.timeout(15_000),
    });
    if (!response.ok) throw new Error(`Firebase-Anmeldung fehlgeschlagen (${response.status})`);
    const body = (await response.json()) as { access_token: string; expires_in: number };
    access = { token: body.access_token, expires: Date.now() + body.expires_in * 1000 };
    return access.token;
  }

  return async (tokens, type = "events") => {
    const authorization = `Bearer ${await accessToken()}`;
    const dead: string[] = [];
    await Promise.all(
      tokens.map(async (token) => {
        const response = await fetch(`https://fcm.googleapis.com/v1/projects/${account.project_id}/messages:send`, {
          method: "POST",
          headers: { authorization, "content-type": "application/json" },
          body: JSON.stringify({ message: { token, data: { type }, android: { priority: "HIGH" } } }),
          signal: AbortSignal.timeout(15_000),
        });
        if (response.status === 404) dead.push(token);
        else if (!response.ok) console.error(`Push fehlgeschlagen (${response.status})`);
      }),
    );
    return dead;
  };
}
