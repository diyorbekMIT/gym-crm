Feature: Trainer workload component
  The workload service validates events and maintains MongoDB monthly summaries.

  Scenario: Add a valid training workload
    Given a new trainer workload record
    When the service receives a 60-minute ADD event for "2026-03-10"
    Then the trainer summary contains 60 minutes for March 2026

  Scenario: Reject an over-delete without changing the summary
    Given a trainer workload summary with 60 minutes for March 2026
    When the service receives a 61-minute DELETE event for "2026-03-10"
    Then the service rejects the event
    And the trainer summary still contains 60 minutes for March 2026

  Scenario: Route an invalid JMS workload event to the dead-letter queue
    Given an invalid workload event is published to the queue
    When the workload listener processes the event
    Then the event is available on the dead-letter queue with a validation reason
