import Container from "@mui/material/Container";
import Typography from "@mui/material/Typography";

export default function CatalogPage() {
  return (
    <Container maxWidth="lg" sx={{ py: 4 }}>
      <Typography
        variant="h4"
        component="h1"
        color="primary.main"
        gutterBottom
        sx={{ fontWeight: 700 }}
      >
        Catálogo de productos
      </Typography>
      <Typography variant="body1" component="p" color="text.secondary">
        Descripción del catálogo
      </Typography>
    </Container>
  );
}
