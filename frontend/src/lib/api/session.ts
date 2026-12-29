/**
 * Error de sesión: no hay un token de acceso disponible porque la sesión
 * expiró o nunca se inició. Permite distinguirlo de los fallos de transporte
 * (red, timeout) en las capas que consumen el token.
 *
 * Módulo sin dependencias: lo comparten el proveedor de identidad y el cliente
 * de cuenta sin añadir código al paquete inicial.
 */
export class SessionExpiredError extends Error {
  constructor(message = "No hay una sesión válida.") {
    super(message);
    this.name = "SessionExpiredError";
  }
}
