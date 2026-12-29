"use client";

import dynamic from "next/dynamic";
import { LoadingState } from "@/components/feedback/LoadingState/LoadingState";

// La cuenta es una ruta privada que solo se usa en el navegador (lee `window`
// para la sesión), así que su código se carga aparte y no engrosa el JS
// inicial (README: presupuesto por ruta, las cargas posteriores se excluyen).
const AccountRoute = dynamic(
  () => import("@/components/account/AccountRoute").then((mod) => mod.AccountRoute),
  {
    ssr: false,
    loading: () => <LoadingState message="Verificando tu sesión..." />,
  },
);

export default function AccountPage() {
  return (
    <section className="catalog">
      <AccountRoute />
    </section>
  );
}
