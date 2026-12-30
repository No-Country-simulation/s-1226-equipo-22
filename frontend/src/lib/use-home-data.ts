"use client";

import { useEffect, useState } from "react";
import { homeDataProvider } from "./home-api-data";
import type { HomeData } from "./home-data";

export function useHomeData(initialData: HomeData) {
  const [data, setData] = useState(initialData);
  const [loading, setLoading] = useState(
    homeDataProvider.source === "api" && initialData.products.length === 0,
  );
  const [error, setError] = useState(false);
  const [attempt, setAttempt] = useState(0);

  useEffect(() => {
    if (homeDataProvider.source === "demo") return;
    const controller = new AbortController();
    homeDataProvider.load(controller.signal).then(
      (result) => {
        if (controller.signal.aborted) return;
        setData(result);
        setLoading(false);
      },
      () => {
        if (controller.signal.aborted) return;
        setError(true);
        setLoading(false);
      },
    );
    return () => controller.abort();
  }, [attempt]);

  const retry = () => {
    setError(false);
    setLoading(true);
    setAttempt((current) => current + 1);
  };
  return { data, loading, error, retry };
}
