"use client";

import Image from "next/image";
import { useState } from "react";
import { imageKitEndpoint } from "@/config/public";
import { imageKitUrl, type ImageVariant } from "@/lib/imagekit";
import styles from "./ProductImage.module.css";

interface ProductImageProps {
  filePath: string | null;
  alt: string;
  variant: ImageVariant;
}

export function ProductImage({ filePath, alt, variant }: ProductImageProps) {
  const src = imageKitUrl(imageKitEndpoint, filePath ?? "", variant);
  const [failed, setFailed] = useState<string | null>(null);

  return (
    <div className={styles.frame}>
      {src && src !== failed ? (
        <Image
          src={src}
          alt={alt}
          fill
          unoptimized
          onError={() => setFailed(src)}
        />
      ) : (
        <span role="img" aria-label={alt + ". Imagen no disponible"}>
          Imagen no disponible
        </span>
      )}
    </div>
  );
}
