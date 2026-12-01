import { CAPABILITY } from "../../shared/api/meApi";
import { useCompany } from "../../shared/company/CompanyContext";

/** ¿Se muestra «Avisos al cliente» en el pedido? Solo a quien puede ver los avisos (ADR-032). */
export function useCanSeeCustomerNotifications(): boolean {
  const { hasCapability } = useCompany();
  return hasCapability(CAPABILITY.CUSTOMER_NOTIFICATIONS_VIEW) || hasCapability(CAPABILITY.CUSTOMER_NOTIFICATIONS_MANAGE);
}
