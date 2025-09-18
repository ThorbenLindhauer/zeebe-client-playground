package io.camunda.example;

import java.net.URI;
import java.net.URISyntaxException;
import java.util.HashMap;
import java.util.Map;
import io.camunda.client.CamundaClient;
import io.camunda.client.CredentialsProvider;
import io.camunda.client.impl.basicauth.BasicAuthCredentialsProviderBuilder;
import io.camunda.zeebe.model.bpmn.Bpmn;
import io.camunda.zeebe.model.bpmn.BpmnModelInstance;

/**
 * Prep for {@link GrpcAuthorizationTestMain}
 */
public class GrpcAuthorizationSetupMain {
  
  public static final String GRPC_ADDRESS = "http://localhost:26500";
  public static final String REST_ADDRESS = "http://localhost:8080";
  public static final String NON_PRIVILEGED_USERNAME = "user";
  public static final String NON_PRIVILEGED_PASSWORD = "password";
  public static final String ADMIN_USERNAME = "demo";
  public static final String ADMIN_PASSWORD = "demo";
  
  public static final String PROCESS_ID = "fooProcess";
  public static final String DECISION_ID = "fooDecision";
  public static final String JOB_TYPE = "fooJob";
  public static final String SIGNAL_NAME = "fooSignal";

  public static void main(String[] args) throws Exception {
    
    CamundaClient adminClient = buildAdminCamundaClient(GRPC_ADDRESS, REST_ADDRESS);

    System.out.println("Client created");
    
    adminClient.newCreateUserCommand()
      .username(NON_PRIVILEGED_USERNAME)
      .password(NON_PRIVILEGED_PASSWORD)
      .email("foo@example.com")
      .name("Whatever")
      .send().join();
    
    createTestEntities(adminClient);
    
    System.out.println("All commands completed successfully");
  }
  
  private static CamundaClient buildAdminCamundaClient(String grpcAddress, String restAddress) throws Exception {
    return CamundaClient.newClientBuilder().grpcAddress(new URI(grpcAddress))
        .restAddress(new URI(restAddress)).credentialsProvider(buildBasicAuthCredentialsProvider()).build();
  }
  
  private static CredentialsProvider buildBasicAuthCredentialsProvider() {
    return new BasicAuthCredentialsProviderBuilder().username(ADMIN_USERNAME).password(ADMIN_PASSWORD).build();
  }
  
  private static void createTestEntities(CamundaClient client) {
    
    BpmnModelInstance modelInstance = Bpmn.createExecutableProcess(PROCESS_ID)
        .startEvent()
        .parallelGateway("split")
        .serviceTask("fooTask")
          .zeebeJobType(JOB_TYPE)
        .endEvent()
        .moveToLastGateway()
        .intermediateCatchEvent()
          .signal(SIGNAL_NAME)
        .endEvent()
        .moveToLastGateway()
        .businessRuleTask()
          .zeebeCalledDecisionId(DECISION_ID)
          .zeebeResultVariable("result")
        .endEvent()
        .moveToLastGateway()
        .userTask()
          .zeebeInputExpression("=assert(doesNotExist, doesNotExist != null)", "fooVar") // triggering an incident
        .endEvent()
        .done();
    
    client.newDeployResourceCommand()
      .addResourceFromClasspath("decision.dmn")
      .addProcessModel(modelInstance, "servicetask.bpmn")
      .send().join();
    
    client
      .newCreateInstanceCommand()
      .bpmnProcessId(PROCESS_ID)
      .latestVersion()
      .variable("var", "val")
      .send().join();
  }
}
