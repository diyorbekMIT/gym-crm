Feature: CRM training component
  The CRM persists training records and emits workload events for accepted trainings.

  Scenario: Create a valid training
    Given a trainee and trainer are registered
    When the trainee creates a 45-minute training on "2026-03-10"
    Then the CRM stores one training
    And the CRM queues one ADD workload event

  Scenario: Reject a training with a non-positive duration
    Given a trainee and trainer are registered
    When the trainee creates a 0-minute training on "2026-03-10"
    Then the CRM rejects the training with an invalid argument
    And no training is stored

  Scenario: Prevent a trainee from creating another trainee's training
    Given a trainee and trainer are registered
    When another user attempts to create the training
    Then the CRM rejects the request as access denied
    And no training is stored
