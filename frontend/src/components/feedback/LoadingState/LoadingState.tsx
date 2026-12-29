import FeedbackContainer from "../FeedbackContainer/FeedbackContainer";
import styles from "../FeedbackContainer/FeedbackContainer.module.css";

interface LoadingStateProps {
  message?: string;
}

export function LoadingState({ message = "Cargando..." }: LoadingStateProps) {
  return (
    <FeedbackContainer role="status">
      <span className={styles.spinner} aria-hidden="true" />
      <p>{message}</p>
    </FeedbackContainer>
  );
}
