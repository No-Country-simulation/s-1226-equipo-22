import CircularProgress from "@mui/material/CircularProgress";
import Typography from "@mui/material/Typography";
import FeedbackContainer from "../FeedbackContainer/FeedbackContainer";

interface LoadingStateProps {
  message?: string;
}

export function LoadingState({ message = "Cargando..." }: LoadingStateProps) {
  return (
    <FeedbackContainer role="status">
      <CircularProgress
        color="primary"
        size={40}
        variant="indeterminate"
        aria-hidden
      />
      <Typography variant="body1" component="p" color="text.secondary">
        {message}
      </Typography>
    </FeedbackContainer>
  );
}
