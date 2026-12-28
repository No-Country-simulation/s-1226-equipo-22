import { EmptyState } from "@/components/feedback/EmptyState/EmptyState";

export default function AccountPage() {
  return (
    <section className="catalog">
      <h1>Mi cuenta</h1>
      <EmptyState
        title="Cuenta de cliente"
        message="El inicio de sesión y la experiencia de cuenta se habilitarán al integrar el flujo de identidad."
      />
    </section>
  );
}
