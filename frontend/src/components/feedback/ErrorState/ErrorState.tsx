import FeedbackContainer from "../FeedbackContainer/FeedbackContainer";

interface ErrorStateProps {
  title?: string;
  message: string;
  onRetry?: () => void;
  retryLabel?: string;
}

export function ErrorState({
  title = "Algo salió mal",
  retryLabel = "Reintentar",
  message,
  onRetry,
}: ErrorStateProps) {
  return (
    <FeedbackContainer role="alert">
      <span aria-hidden="true">⚠</span>
      <h2>{title}</h2>
      <p>{message}</p>
      {onRetry && (
        <button type="button" onClick={onRetry}>
          {retryLabel}
        </button>
      )}
    </FeedbackContainer>
  );
}
