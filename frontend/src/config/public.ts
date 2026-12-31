function publicEndpoint(value: string, allowLocal = false) {
  const url = new URL(value);
  const local =
    allowLocal &&
    url.protocol === "http:" &&
    ["localhost", "127.0.0.1", "[::1]"].includes(url.hostname);
  if (
    (!local && url.protocol !== "https:") ||
    url.username ||
    url.password ||
    url.search ||
    url.hash
  ) {
    throw new Error(
      "La URL pública debe usar HTTPS (excepto API local), sin credenciales, parámetros ni fragmentos.",
    );
  }
  return url.href.replace(/\/+$/, "");
}

export const apiUrl = publicEndpoint(
  process.env.NEXT_PUBLIC_API_URL || "http://localhost:8080",
  true,
);
const imageEndpoint = process.env.NEXT_PUBLIC_IMAGEKIT_URL_ENDPOINT;
export const imageKitEndpoint = imageEndpoint
  ? publicEndpoint(imageEndpoint)
  : undefined;

export const turnstileSiteKey = process.env.NEXT_PUBLIC_TURNSTILE_SITE_KEY?.trim();
export const agentContactEmail =
  process.env.NEXT_PUBLIC_AGENT_CONTACT_EMAIL?.trim() || "ecoshop.marketplace@gmail.com";
