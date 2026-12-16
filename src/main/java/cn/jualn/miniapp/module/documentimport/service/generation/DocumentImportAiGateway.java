package cn.jualn.miniapp.module.documentimport.service.generation;

@FunctionalInterface
public interface DocumentImportAiGateway {
    String generate(String prompt);
    default String modelName() { return "unknown"; }
}
