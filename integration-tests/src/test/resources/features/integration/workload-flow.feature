Feature: CRM and trainer workload integration
  CRM workload events are consumed asynchronously and persisted by the workload service.

  Scenario: Persist a workload summary from a CRM training
    Given a new CRM trainee and trainer
    When the CRM creates a 45-minute training on "2026-03-10"
    Then the workload service eventually reports 45 minutes for March 2026

  Scenario: Do not create workload for a rejected CRM training
    Given a new CRM trainee and trainer
    When the CRM attempts to create a 0-minute training on "2026-03-10"
    Then the CRM rejects the training
    And the workload service has no summary for that trainer

  Scenario: Dead-letter an invalid event sent by the CRM producer
    Given a new CRM trainee and trainer
    When the CRM producer sends a workload event with an invalid duration
    Then the workload dead-letter queue contains the rejected event
