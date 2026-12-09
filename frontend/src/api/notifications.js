import { apiRequest } from "./client";

export async function getNotifications(customerId, auth) {
  const query = customerId ? `?customerId=${encodeURIComponent(customerId)}` : "";
  return apiRequest(`/notifications${query}`, {}, auth);
}

export async function getCustomerNotifications(customerId, auth) {
  return apiRequest(`/notifications/customer/${encodeURIComponent(customerId)}`, {}, auth);
}

export async function getEmailLogs(customerId, auth) {
  const query = customerId ? `?customerId=${encodeURIComponent(customerId)}` : "";
  return apiRequest(`/notifications/email-logs${query}`, {}, auth);
}

export async function triggerMonthEndStatements(month, auth) {
  const query = month ? `?month=${encodeURIComponent(month)}` : "";
  return apiRequest(`/admin/statements/month-end${query}`, { method: "POST" }, auth);
}
