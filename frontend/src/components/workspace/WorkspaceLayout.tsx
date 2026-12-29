import Link from "next/link";
import type { ReactNode } from "react";
import styles from "./WorkspaceLayout.module.css";

export type WorkspaceLink = { href: string; label: string };

// Shared presentation for company and platform panels when their routes are enabled.
export function WorkspaceLayout({
  title,
  links,
  currentPath,
  children,
}: {
  title: string;
  links: WorkspaceLink[];
  currentPath: string;
  children: ReactNode;
}) {
  return (
    <section className={styles.workspace}>
      <h1>{title}</h1>
      <div className={styles.body}>
        <nav aria-label={title}>
          {links.map(({ href, label }) => (
            <Link
              key={href}
              href={href}
              aria-current={currentPath === href ? "page" : undefined}
            >
              {label}
            </Link>
          ))}
        </nav>
        <div className={styles.content}>{children}</div>
      </div>
    </section>
  );
}
