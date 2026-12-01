package com.gym.workload.model;

import org.springframework.data.annotation.Id;
import org.springframework.data.annotation.Version;
import org.springframework.data.mongodb.core.index.CompoundIndex;
import org.springframework.data.mongodb.core.index.Indexed;
import org.springframework.data.mongodb.core.mapping.Document;

import java.util.ArrayList;
import java.util.List;

@Document(collection = "trainer_workloads")
@CompoundIndex(
        name = "trainer_name_idx",
        def = "{'trainerFirstName': 1, 'trainerLastName': 1}"
)
public class TrainerWorkloadDocument {

    @Id
    private String id;

    @Indexed(unique = true)
    private String trainerUsername;

    private String trainerFirstName;
    private String trainerLastName;
    private Boolean trainerStatus;
    private List<YearSummary> years = new ArrayList<>();
    private List<String> processedWorkloadEvents = new ArrayList<>();
    @Version
    private Long version;

    public TrainerWorkloadDocument() {
    }

    public TrainerWorkloadDocument(
            String trainerUsername,
            String trainerFirstName,
            String trainerLastName,
            Boolean trainerStatus
    ) {
        this.trainerUsername = trainerUsername;
        this.trainerFirstName = trainerFirstName;
        this.trainerLastName = trainerLastName;
        this.trainerStatus = trainerStatus;
    }

    public String getId() {
        return id;
    }

    public void setId(String id) {
        this.id = id;
    }

    public String getTrainerUsername() {
        return trainerUsername;
    }

    public void setTrainerUsername(String trainerUsername) {
        this.trainerUsername = trainerUsername;
    }

    public String getTrainerFirstName() {
        return trainerFirstName;
    }

    public void setTrainerFirstName(String trainerFirstName) {
        this.trainerFirstName = trainerFirstName;
    }

    public String getTrainerLastName() {
        return trainerLastName;
    }

    public void setTrainerLastName(String trainerLastName) {
        this.trainerLastName = trainerLastName;
    }

    public Boolean getTrainerStatus() {
        return trainerStatus;
    }

    public void setTrainerStatus(Boolean trainerStatus) {
        this.trainerStatus = trainerStatus;
    }

    public List<YearSummary> getYears() {
        return years;
    }

    public void setYears(List<YearSummary> years) {
        this.years = years;
    }

    public List<String> getProcessedWorkloadEvents() {
        return processedWorkloadEvents;
    }

    public void setProcessedWorkloadEvents(List<String> processedWorkloadEvents) {
        this.processedWorkloadEvents = processedWorkloadEvents;
    }

    public static class YearSummary {

        private Integer year;
        private List<MonthSummary> months = new ArrayList<>();

        public YearSummary() {
        }

        public YearSummary(Integer year) {
            this.year = year;
        }

        public YearSummary(Integer year, List<MonthSummary> months) {
            this.year = year;
            this.months = months;
        }

        public Integer getYear() {
            return year;
        }

        public void setYear(Integer year) {
            this.year = year;
        }

        public List<MonthSummary> getMonths() {
            return months;
        }

        public void setMonths(List<MonthSummary> months) {
            this.months = months;
        }
    }

    public static class MonthSummary {

        private Integer month;
        private Integer trainingSummaryDuration;

        public MonthSummary() {
        }

        public MonthSummary(Integer month, Integer trainingSummaryDuration) {
            this.month = month;
            this.trainingSummaryDuration = trainingSummaryDuration;
        }

        public Integer getMonth() {
            return month;
        }

        public void setMonth(Integer month) {
            this.month = month;
        }

        public Integer getTrainingSummaryDuration() {
            return trainingSummaryDuration;
        }

        public void setTrainingSummaryDuration(Integer trainingSummaryDuration) {
            this.trainingSummaryDuration = trainingSummaryDuration;
        }
    }
}
