package io.camunda.example;

import java.net.URI;
import java.time.Duration;
import io.camunda.client.CamundaClient;
import io.camunda.client.CredentialsProvider;
import io.camunda.client.api.command.ClientStatusException;
import io.camunda.client.api.command.FinalCommandStep;
import io.camunda.client.api.command.MigrationPlan;
import io.camunda.client.api.response.ActivateJobsResponse;
import io.camunda.client.impl.basicauth.BasicAuthCredentialsProviderBuilder;

public class GrpcAuthorizationTestMain {

  // set these values correctly after running the test setup
  public static final long PROCESS_KEY = 2251799813685478L;
  public static final long PROCESS_INSTANCE_KEY = 2251799813685316L;
  public static final long JOB_KEY = 2251799813685326L;
  public static final long INCIDENT_KEY = 2251799813685370L;

  public static void main(String[] args) throws Exception {
    
    CamundaClient client = buildNonPrivilegedCamundaClient(GrpcAuthorizationSetupMain.GRPC_ADDRESS, GrpcAuthorizationSetupMain.REST_ADDRESS);
    
    sendCommandAndExpectPermissionFailure(
        client.newCreateInstanceCommand().bpmnProcessId(GrpcAuthorizationSetupMain.PROCESS_ID).latestVersion(),
        "CREATE", "CREATE_PROCESS_INSTANCE", "PROCESS_DEFINITION", GrpcAuthorizationSetupMain.PROCESS_ID);

    sendCommandAndExpectPermissionFailure(
        client.newCreateInstanceCommand().bpmnProcessId(GrpcAuthorizationSetupMain.PROCESS_ID).latestVersion().withResult(),
        "CREATE_WITH_AWAITING_RESULT", "CREATE_PROCESS_INSTANCE", "PROCESS_DEFINITION", GrpcAuthorizationSetupMain.PROCESS_ID);
    
    sendCommandAndExpectPermissionFailure(
        client.newBroadcastSignalCommand().signalName(GrpcAuthorizationSetupMain.SIGNAL_NAME),
        "BROADCAST", "UPDATE_PROCESS_INSTANCE", "PROCESS_DEFINITION", GrpcAuthorizationSetupMain.PROCESS_ID);
    
    sendCommandAndExpectPermissionFailure(
        client.newCancelInstanceCommand(PROCESS_INSTANCE_KEY),
        "CANCEL", "CANCEL_PROCESS_INSTANCE", "PROCESS_DEFINITION", GrpcAuthorizationSetupMain.PROCESS_ID);
    
    ActivateJobsResponse activatedJobs = client.newActivateJobsCommand().jobType(GrpcAuthorizationSetupMain.JOB_TYPE)
        .maxJobsToActivate(1)
        .timeout(Duration.ofSeconds(5))
        .send()
        .join();
    
    if (!activatedJobs.getJobs().isEmpty()) {
      throw new RuntimeException("Did not expect to receive jobs");
    }
    
    sendCommandAndExpectPermissionFailure(
        client.newCompleteCommand(JOB_KEY),
        "COMPLETE", "UPDATE_PROCESS_INSTANCE", "PROCESS_DEFINITION", GrpcAuthorizationSetupMain.PROCESS_ID);
    
    sendCommandAndExpectPermissionFailure(
        client.newEvaluateDecisionCommand().decisionId(GrpcAuthorizationSetupMain.DECISION_ID),
        "EVALUATE", "CREATE_DECISION_INSTANCE", "DECISION_DEFINITION", GrpcAuthorizationSetupMain.DECISION_ID);
    
    sendCommandAndExpectFailure(
        client.newDeployResourceCommand().addResourceFromClasspath("decision.dmn"), 
        "Insufficient permissions to perform operation 'CREATE' on resource 'RESOURCE'");

    sendCommandAndExpectPermissionFailure(
        client.newDeleteResourceCommand(PROCESS_KEY),
        "DELETE", "DELETE_PROCESS", "RESOURCE", GrpcAuthorizationSetupMain.PROCESS_ID);

    sendCommandAndExpectPermissionFailure(
        client.newFailCommand(JOB_KEY).retries(1),
        "FAIL", "UPDATE_PROCESS_INSTANCE", "PROCESS_DEFINITION", GrpcAuthorizationSetupMain.PROCESS_ID);
    
    sendCommandAndExpectPermissionFailure(
        client.newModifyProcessInstanceCommand(PROCESS_INSTANCE_KEY).activateElement("foo"),
        "MODIFY", "MODIFY_PROCESS_INSTANCE", "PROCESS_DEFINITION", GrpcAuthorizationSetupMain.PROCESS_ID);
    
    MigrationPlan migrationPlan = MigrationPlan.newBuilder()
        .withTargetProcessDefinitionKey(123L)
        .addMappingInstruction("foo", "bar")
        .build();
    
    sendCommandAndExpectPermissionFailure(
        client.newMigrateProcessInstanceCommand(PROCESS_INSTANCE_KEY).migrationPlan(migrationPlan),
        "MIGRATE", "UPDATE_PROCESS_INSTANCE", "PROCESS_DEFINITION", GrpcAuthorizationSetupMain.PROCESS_ID);

    sendCommandAndExpectFailure(
        client.newPublishMessageCommand().messageName("foo").withoutCorrelationKey(), 
        "Insufficient permissions to perform operation 'CREATE' on resource 'MESSAGE'");

    sendCommandAndExpectPermissionFailure(
        client.newResolveIncidentCommand(INCIDENT_KEY),
        "RESOLVE", "UPDATE_PROCESS_INSTANCE", "PROCESS_DEFINITION", GrpcAuthorizationSetupMain.PROCESS_ID);

    sendCommandAndExpectPermissionFailure(
        client.newSetVariablesCommand(PROCESS_INSTANCE_KEY).variable("foo", "bar"),
        "UPDATE", "UPDATE_PROCESS_INSTANCE", "PROCESS_DEFINITION", GrpcAuthorizationSetupMain.PROCESS_ID);

    sendCommandAndExpectPermissionFailure(
        client.newThrowErrorCommand(JOB_KEY).errorCode("foo"),
        "THROW_ERROR", "UPDATE_PROCESS_INSTANCE", "PROCESS_DEFINITION", GrpcAuthorizationSetupMain.PROCESS_ID);

    sendCommandAndExpectPermissionFailure(
        client.newUpdateRetriesCommand(JOB_KEY).retries(1),
        "UPDATE_RETRIES", "UPDATE_PROCESS_INSTANCE", "PROCESS_DEFINITION", GrpcAuthorizationSetupMain.PROCESS_ID);

    sendCommandAndExpectPermissionFailure(
        client.newUpdateTimeoutCommand(JOB_KEY).timeout(1L),
        "UPDATE_TIMEOUT", "UPDATE_PROCESS_INSTANCE", "PROCESS_DEFINITION", GrpcAuthorizationSetupMain.PROCESS_ID);
    
    // expecting no failure here as it only requires an authenticated user
    client.newTopologyRequest();
  }
  
  private static CamundaClient buildNonPrivilegedCamundaClient(String grpcAddress, String restAddress) throws Exception {
    return CamundaClient.newClientBuilder().grpcAddress(new URI(grpcAddress))
//        .restAddress(new URI(restAddress))
        .preferRestOverGrpc(false)
        .credentialsProvider(buildBasicAuthCredentialsProvider()).build();
  }
  
  private static CredentialsProvider buildBasicAuthCredentialsProvider() {
    return new BasicAuthCredentialsProviderBuilder().username(GrpcAuthorizationSetupMain.NON_PRIVILEGED_USERNAME).password(GrpcAuthorizationSetupMain.NON_PRIVILEGED_PASSWORD).build();
  }
  
  private static void sendCommandAndExpectFailure(FinalCommandStep<?> command, String expectedFailureMessage) {
    
    System.out.println("Sending command " + command.getClass().getSimpleName());
    
    try {
      Object response = command.send().join();
      throw new RuntimeException("Command was unexpectedly successful with response " + response);
    } catch (Exception e) {
      if (!(e instanceof ClientStatusException)) {
        fail("Exception doesn't have excepted type", e);
      }
      
      if (!e.getMessage().contains(expectedFailureMessage)) {
        fail("Exception doesn't match expected message: " + expectedFailureMessage, e);
      }
      
      System.out.println("Failed according to expectation");
    }
    
  }
  
  private static void sendCommandAndExpectPermissionFailure(FinalCommandStep<?> command, 
      String commandName, String operation, String resource, String resourceId) {
    
    StringBuilder stringBuilder = new StringBuilder();
        stringBuilder.append("Command '%s' rejected with code 'FORBIDDEN': Insufficient permissions to perform ");
        stringBuilder.append("operation '%s' on resource '%s', required resource identifiers are one of '[*, %s]");
  
    String expectedFailureMessage = stringBuilder.toString().formatted(commandName, operation, resource, resourceId);
    
    sendCommandAndExpectFailure(command, expectedFailureMessage);
  }
  
  private static void fail(String message, Exception e) {
    if (e != null) {
      throw new RuntimeException(message, e);
    } else {
      throw new RuntimeException(message);
    }
  }
}
