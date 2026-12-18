package org.sopt.makers.internal.sopmodam.domain;

import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.sopt.makers.internal.common.AuditingTimeEntity;

import jakarta.persistence.*;
import java.time.LocalDateTime;

@Entity
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@AllArgsConstructor(access = AccessLevel.PROTECTED)
@Builder
@Table(name = "sopmodam_round")
public class SopmodamRound extends AuditingTimeEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false)
    private Integer generation;

    @Column(nullable = false)
    private String eventName;

    @Column(nullable = false)
    private LocalDateTime voteStartAt;

    @Column(nullable = false)
    private LocalDateTime voteEndAt;

    private Long selectedQuestionId;

    @Column(nullable = false)
    private LocalDateTime answerEndAt;

    // 답변 공개 마감 시각. null 이면 공개 마감이 없다
    private LocalDateTime revealEndAt;

    public void selectQuestion(Long questionId) {
        this.selectedQuestionId = questionId;
    }

    // 공개 마감 시각 정각부터 마감으로 본다. 일정 경계 규칙(시작 포함, 종료 미포함)과 같다
    public boolean isRevealEnded(LocalDateTime now) {
        return revealEndAt != null && !now.isBefore(revealEndAt);
    }

    public void updateRound(
        Integer generation,
        String eventName,
        LocalDateTime voteStartAt,
        LocalDateTime voteEndAt,
        LocalDateTime answerEndAt,
        LocalDateTime revealEndAt
    ) {
        this.generation = generation;
        this.eventName = eventName;
        this.voteStartAt = voteStartAt;
        this.voteEndAt = voteEndAt;
        this.answerEndAt = answerEndAt;
        this.revealEndAt = revealEndAt;
    }
}
