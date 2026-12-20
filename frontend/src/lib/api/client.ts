import createClient from "openapi-fetch";
import { apiUrl } from "@/config/public";
import type { paths } from "./schema";

export const apiClient = createClient<paths>({ baseUrl: apiUrl });
