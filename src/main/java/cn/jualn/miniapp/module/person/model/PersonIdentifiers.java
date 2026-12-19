package cn.jualn.miniapp.module.person.model;

public final class PersonIdentifiers {
    private PersonIdentifiers() {}

    public record Namespace(String identifierType, String namespace, String displayName) {
    }

    public record IdentifierCreate(String identifierType, String namespace, String value, String verification,
                                   String reason, String verificationReference, String personVersion) {
    }

    public record IdentifierChange(String action, String value, String reason, String verificationReference) {
    }

    public record Identifier(String identifierId, String personId, String identifierType, String namespace,
                             String valueMasked, String verification, String status, String version,
                             String sourceReference) {
    }

    public record IdentifierValue(String identifierId, String personId, String value, String version) {
    }
}
