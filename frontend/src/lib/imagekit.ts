export type ImageVariant = "thumbnail" | "detail";

export function imageKitUrl(
  endpoint: string | undefined,
  filePath: string,
  variant: ImageVariant,
) {
  if (!endpoint || !filePath.startsWith("/")) return null;
  const segments = filePath.slice(1).split("/");
  if (
    segments.some(
      (part) => !part || part === "." || part === ".." || /[\\?#:]/.test(part),
    )
  )
    return null;
  const path = segments.map(encodeURIComponent).join("/");
  const transform = variant === "thumbnail" ? "w-400,q-75" : "w-1000,q-80";
  return endpoint + "/" + path + "?tr=" + transform + ",f-webp";
}
