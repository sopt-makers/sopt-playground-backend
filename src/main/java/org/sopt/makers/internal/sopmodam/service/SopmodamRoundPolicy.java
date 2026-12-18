package org.sopt.makers.internal.sopmodam.service;

import java.time.LocalDateTime;

import org.sopt.makers.internal.exception.BadRequestException;
import org.sopt.makers.internal.sopmodam.domain.SopmodamRound;
import org.sopt.makers.internal.sopmodam.domain.enums.SopmodamNotificationTargetType;
import org.sopt.makers.internal.sopmodam.domain.enums.SopmodamPhase;
import org.springframework.stereotype.Component;

@Component
public class SopmodamRoundPolicy {

    public void validateScheduleOrder(LocalDateTime voteStartAt, LocalDateTime voteEndAt, LocalDateTime answerEndAt) {
        if (!voteStartAt.isBefore(voteEndAt) || !voteEndAt.isBefore(answerEndAt)) {
            throw new BadRequestException("일정은 투표 시작 < 투표 마감 < 답변 마감 순서여야 합니다.");
        }
    }

    // 공개 마감은 선택값이다. 값이 있으면 공개 기간 [답변 마감, 공개 마감) 이 비어 있으면 안 된다
    public void validateRevealEnd(LocalDateTime answerEndAt, LocalDateTime revealEndAt) {
        if (revealEndAt != null && !answerEndAt.isBefore(revealEndAt)) {
            throw new BadRequestException("답변 공개 마감은 답변 마감보다 늦어야 합니다.");
        }
    }

    public void validateAnsweringPhase(SopmodamRound round, LocalDateTime now) {
        if (SopmodamPhase.of(round, now) != SopmodamPhase.ANSWERING) {
            throw new BadRequestException("답변 모집 기간이 아닙니다.");
        }
    }

    // 이미 지난 일정 지점은 바꿀 수 없다. 진행 단계는 수정 전 회차 일정으로 판단한다
    public void validateScheduleChange(
        SopmodamRound round,
        LocalDateTime voteStartAt,
        LocalDateTime voteEndAt,
        LocalDateTime now
    ) {
        SopmodamPhase phase = SopmodamPhase.of(round, now);
        if (phase != SopmodamPhase.SCHEDULED && !round.getVoteStartAt().isEqual(voteStartAt)) {
            throw new BadRequestException("투표가 시작된 회차는 투표 시작 시각을 변경할 수 없습니다.");
        }
        boolean isVoteEnded = phase == SopmodamPhase.ANSWERING || phase == SopmodamPhase.REVEALED;
        if (isVoteEnded && !round.getVoteEndAt().isEqual(voteEndAt)) {
            throw new BadRequestException("투표가 종료된 회차는 투표 마감 시각을 변경할 수 없습니다.");
        }
    }

    // 투표가 시작되면 득표가 쌓이므로 질문은 투표 시작 전에만 추가·수정·삭제할 수 있다
    public void validateQuestionEditable(SopmodamRound round, LocalDateTime now) {
        if (SopmodamPhase.of(round, now) != SopmodamPhase.SCHEDULED) {
            throw new BadRequestException("투표가 시작된 회차의 질문은 변경할 수 없습니다.");
        }
    }

    // 미참여·미작성 대상은 해당 기간이 아니면 의미가 없으므로 그 기간에만 추출한다
    public void validateNotificationTargetPhase(
        SopmodamRound round,
        SopmodamNotificationTargetType type,
        LocalDateTime now
    ) {
        SopmodamPhase phase = SopmodamPhase.of(round, now);
        if (type == SopmodamNotificationTargetType.NOT_VOTED && phase != SopmodamPhase.VOTING) {
            throw new BadRequestException("투표 미참여 대상은 투표 기간에만 추출할 수 있습니다.");
        }
        if (type == SopmodamNotificationTargetType.NOT_ANSWERED && phase != SopmodamPhase.ANSWERING) {
            throw new BadRequestException("경험담 미작성 대상은 답변 모집 기간에만 추출할 수 있습니다.");
        }
    }
}
