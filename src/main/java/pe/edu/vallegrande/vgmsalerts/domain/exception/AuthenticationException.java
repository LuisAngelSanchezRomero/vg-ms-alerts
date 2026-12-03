package pe.edu.vallegrande.vgmsalerts.domain.exception;

/**
 * SEC-017: Lanzada cuando falta o es inválida la autenticación (identidad o token ausente).
 * Se mapea a HTTP 401 Unauthorized.
 * Distinta de UnauthorizedException (403 Forbidden) que indica permisos insuficientes.
 */
public class AuthenticationException extends RuntimeException {
    public AuthenticationException(String message) {
        super(message);
    }
}
