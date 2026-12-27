import HomeContent from "@/components/home/HomeContent";
import { demoHomeProvider } from "@/lib/home-data";

export default async function Home() {
  const initialData = await demoHomeProvider.load();
  return <HomeContent initialData={initialData} />;
}
