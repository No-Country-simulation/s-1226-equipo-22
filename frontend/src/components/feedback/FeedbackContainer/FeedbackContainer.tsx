import type { ReactNode } from "react";
import styles from "./FeedbackContainer.module.css";

type FeedbackRole = "status" | "alert";
interface FeedbackContainerProps {
  role: FeedbackRole;
  children: ReactNode;
}

export default function FeedbackContainer({
  role,
  children,
}: FeedbackContainerProps) {
  return (
    <div role={role} className={styles.container}>
      {children}
    </div>
  );
}
