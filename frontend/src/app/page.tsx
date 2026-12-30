import HomeContent from "@/components/home/HomeContent";
import { getCatalogExport } from "@/lib/catalog-build-data";
import { toHomeData } from "@/lib/home-data";

export default async function Home() {
  const catalog = await getCatalogExport();
  return <HomeContent initialData={toHomeData(catalog)} />;
}
