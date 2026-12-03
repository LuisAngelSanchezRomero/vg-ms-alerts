package pe.edu.vallegrande.vgmsalerts.infrastructure.exception.custom;

public class ClientCommunicationException extends RuntimeException {

    public ClientCommunicationException(String message) {
        super(message);
    }

    public ClientCommunicationException(String message, Throwable cause) {
        super(message, cause);
    }
}

