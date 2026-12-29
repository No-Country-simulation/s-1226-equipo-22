type IconName =
  | "search"
  | "account"
  | "cart"
  | "leaf"
  | "shield"
  | "truck"
  | "lock"
  | "menu"
  | "login"
  | "logout";
const paths: Record<IconName, string> = {
  search: "M10.5 17a6.5 6.5 0 1 0 0-13 6.5 6.5 0 0 0 0 13Zm5-1.5L21 21",
  account:
    "M12 12a4.5 4.5 0 1 0 0-9 4.5 4.5 0 0 0 0 9ZM3 21c0-4 4-7 9-7s9 3 9 7H3Z",
  cart: "M2 4h3l3 12h11l3-9H6m4 14a1.5 1.5 0 1 0 0-3 1.5 1.5 0 0 0 0 3Zm8 0a1.5 1.5 0 1 0 0-3 1.5 1.5 0 0 0 0 3Z",
  leaf: "M20 3C9 3 3 7 4 15c1 5 7 7 12 3 4-4 4-10 4-15ZM4 21c3-7 7-11 13-15",
  shield: "M12 2 3 6v6c0 5 4 8 9 10 5-2 9-5 9-10V6l-9-4Zm-4 10 3 3 5-6",
  truck:
    "M2 5h12v12H2V5Zm12 5h4l4 4v3h-8m-8 3a2 2 0 1 0 0-4 2 2 0 0 0 0 4Zm12 0a2 2 0 1 0 0-4 2 2 0 0 0 0 4Z",
  lock: "M5 10h14v11H5V10Zm3 0V7a4 4 0 0 1 8 0v3m-4 4v3",
  menu: "M3 6h18M3 12h18M3 18h18",
  login: "M14 3h5a2 2 0 0 1 2 2v14a2 2 0 0 1-2 2h-5M10 17l5-5-5-5M15 12H3",
  logout: "M10 3H5a2 2 0 0 0-2 2v14a2 2 0 0 0 2 2h5M16 17l5-5-5-5M21 12H9",
};
export default function SiteIcon({ name }: { name: IconName }) {
  return (
    <svg
      width="24"
      height="24"
      viewBox="0 0 24 24"
      fill="none"
      stroke="currentColor"
      strokeWidth="1.8"
      strokeLinecap="round"
      strokeLinejoin="round"
      aria-hidden="true"
    >
      <path d={paths[name]} />
    </svg>
  );
}
