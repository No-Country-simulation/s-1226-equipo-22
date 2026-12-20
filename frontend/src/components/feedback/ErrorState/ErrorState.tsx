import Typography from "@mui/material/Typography";
import Button from "@mui/material/Button";
import ErrorOutlineIcon from "@mui/icons-material/ErrorOutlined";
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
      <ErrorOutlineIcon
        color="error"
        sx={{
          fontSize: "48px",
        }}
        aria-hidden
      />
      <Typography
        variant="h6"
        component="h2"
        color="text.primary"
        sx={{
          fontWeight: 600,
        }}
      >
        {title}
      </Typography>
      <Typography variant="body1" component="p" color="text.secondary">
        {message}
      </Typography>
      {onRetry && (
        <Button variant="contained" color="primary" onClick={onRetry}>
          {retryLabel}
        </Button>
      )}
    </FeedbackContainer>
  );
}
