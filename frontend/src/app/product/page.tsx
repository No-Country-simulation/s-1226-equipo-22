import { Suspense } from "react";
import ProductDetail from "@/components/catalog/ProductDetail";
import { LoadingState } from "@/components/feedback/LoadingState/LoadingState";

export default function ProductPage() {
  return <Suspense fallback={<LoadingState />}><ProductDetail /></Suspense>;
}
