import Link from "next/link";
import type { ReactNode } from "react";
import styles from "./WorkspaceLayout.module.css";

export type WorkspaceLink = { href: string; label: string };

// Shared presentation for company and platform panels when their routes are enabled.
export function WorkspaceLayout({
  title,
  links,
  currentPath,
  onNavigate,
  children,
}: {
  title: string;
  links: WorkspaceLink[];
  currentPath: string;
  onNavigate?: (href: string) => void;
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
              onClick={onNavigate ? (event) => {
                event.preventDefault();
                onNavigate(href);
              } : undefined}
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
