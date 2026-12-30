import HomeContent from "@/components/home/HomeContent";
import { emptyHomeData } from "@/lib/home-data";

export default function Home() {
  return <HomeContent initialData={emptyHomeData} />;
}
