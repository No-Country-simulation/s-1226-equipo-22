import Typography from "@mui/material/Typography";
import Button from "@mui/material/Button";
import type { ReactNode } from "react";
import FeedbackContainer from "../FeedbackContainer/FeedbackContainer";

interface EmptyStateProps {
  title: string;
  message: string;
  actionLabel?: string;
  onAction?: () => void;
  icon?: ReactNode;
}

export function EmptyState({
  title,
  message,
  actionLabel,
  onAction,
  icon,
}: EmptyStateProps) {
  return (
    <FeedbackContainer role="status">
      {icon}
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
      {onAction && actionLabel && (
        <Button variant="contained" color="primary" onClick={onAction}>
          {actionLabel}
        </Button>
      )}
    </FeedbackContainer>
  );
}
