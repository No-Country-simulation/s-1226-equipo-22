import Box from "@mui/material/Box";
import type { ReactNode } from "react";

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
    <Box
      role={role}
      sx={{
        display: "flex",
        flexDirection: "column",
        alignItems: "center",
        justifyContent: "center",
        gap: 2,
        py: 6,
        px: 2,
        textAlign: "center",
      }}
    >
      {children}
    </Box>
  );
}
