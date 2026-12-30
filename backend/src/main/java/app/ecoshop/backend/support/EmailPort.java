package app.ecoshop.backend.support;

public interface EmailPort {
    void send(Message message);

    record Message(String recipient, String subject, String body) {}
}
