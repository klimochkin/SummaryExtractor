package demo.summaryextractor.llm;

import demo.summaryextractor.common.LLMException;

public interface LLMClient {

    String generateSummary(String documentText) throws LLMException;
}