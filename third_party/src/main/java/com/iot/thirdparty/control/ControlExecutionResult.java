package com.iot.thirdparty.control;

/** 厂商控制接口同步执行结果。 */
public class ControlExecutionResult {

    private final boolean success;
    private final String requestBody;
    private final String response;
    private final String feedbackMode;

    public ControlExecutionResult(boolean success, String requestBody, String response, String feedbackMode) {
        this.success = success;
        this.requestBody = requestBody;
        this.response = response;
        this.feedbackMode = feedbackMode;
    }

    public boolean isSuccess() { return success; }
    public String getRequestBody() { return requestBody; }
    public String getResponse() { return response; }
    public String getFeedbackMode() { return feedbackMode; }
}
