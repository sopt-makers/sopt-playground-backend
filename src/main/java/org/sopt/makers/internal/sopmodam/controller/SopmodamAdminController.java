package org.sopt.makers.internal.sopmodam.controller;

import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.List;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.sopt.makers.internal.popup.auth.AdminKeyValidator;
import org.sopt.makers.internal.sopmodam.domain.enums.SopmodamNotificationTargetType;
import org.sopt.makers.internal.sopmodam.dto.request.SopmodamQuestionCreateRequest;
import org.sopt.makers.internal.sopmodam.dto.request.SopmodamQuestionCreateRequest;
import org.sopt.makers.internal.sopmodam.dto.request.SopmodamQuestionUpdateRequest;
import org.sopt.makers.internal.sopmodam.dto.request.SopmodamRoundCreateRequest;
import org.sopt.makers.internal.sopmodam.dto.request.SopmodamRoundUpdateRequest;
import org.sopt.makers.internal.sopmodam.dto.request.SopmodamSelectQuestionRequest;
import org.sopt.makers.internal.sopmodam.dto.response.SopmodamAnswerListResponse;
import org.sopt.makers.internal.sopmodam.dto.response.SopmodamRoundDetailResponse;
import org.sopt.makers.internal.sopmodam.dto.response.SopmodamRoundSummaryResponse;
import org.sopt.makers.internal.sopmodam.service.SopmodamAdminService;
import org.sopt.makers.internal.sopmodam.util.NotificationTargetCsvUtil;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

// admin-key 헤더가 없을 때 500 이 아니라 403 을 주도록 required = false 로 받고 AdminKeyValidator 가 검증한다
@RestController
@RequiredArgsConstructor
@RequestMapping("/api/v1/admin/sopmodam")
@Tag(name = "Sopmodam 어드민 API", description = "솝모담 회차·질문 운영 API (admin-key 헤더 필수)")
public class SopmodamAdminController {

    private static final ZoneId KST = ZoneId.of("Asia/Seoul");
    private static final MediaType TEXT_CSV = new MediaType("text", "csv", StandardCharsets.UTF_8);

    private final SopmodamAdminService sopmodamAdminService;
    private final AdminKeyValidator adminKeyValidator;

    @Operation(
        summary = "솝모담 회차 생성 API",
        description = """
            회차를 질문과 함께 생성합니다. 응답은 회차 상세 조회와 같은 형식입니다.
            - 일정은 voteStartAt < voteEndAt < answerEndAt 순서여야 합니다. 모든 일시는 KST 이며 시작 포함·종료 미포함으로 판단합니다.
            - 마감 시각은 다음 날 00:00:00 으로 넣는 것을 권장합니다.
            - 다른 회차와 [voteStartAt, answerEndAt) 구간이 겹치면 409 입니다.
            - revealEndAt(답변 공개 마감)은 선택입니다. 비우면 공개 마감이 없고, 값이 있으면 answerEndAt 보다 늦어야 합니다(400). 겹침 검사에는 쓰지 않습니다.
            - 질문은 2개 이상이어야 하고, 입력한 순서대로 등록됩니다.
            """
    )
    @PostMapping("/rounds")
    public ResponseEntity<SopmodamRoundDetailResponse> createRound(
        @Parameter(description = "어드민 키", required = true)
        @RequestHeader(value = "admin-key", required = false) String adminKey,
        @RequestBody @Valid SopmodamRoundCreateRequest request
    ) {
        adminKeyValidator.validate(adminKey);
        return ResponseEntity.status(HttpStatus.CREATED).body(sopmodamAdminService.createRound(request));
    }

    @Operation(
        summary = "솝모담 회차 목록 조회 API",
        description = """
            모든 회차를 투표 시작 시각(voteStartAt) 내림차순으로 조회합니다. 페이지네이션은 없습니다.
            - phase: SCHEDULED(투표 시작 전) / VOTING / ANSWERING / REVEALED. 다음 회차가 시작된 지난 회차도 REVEALED 입니다.
            - revealEndAt: 답변 공개 마감 시각. 공개 마감이 없으면 null 입니다. 공개 마감이 지나도 phase 는 REVEALED 입니다.
            """
    )
    @GetMapping("/rounds")
    public ResponseEntity<List<SopmodamRoundSummaryResponse>> getRounds(
        @Parameter(description = "어드민 키", required = true)
        @RequestHeader(value = "admin-key", required = false) String adminKey
    ) {
        adminKeyValidator.validate(adminKey);
        return ResponseEntity.status(HttpStatus.OK).body(sopmodamAdminService.getRounds());
    }

    @Operation(
        summary = "솝모담 회차 상세 조회 API",
        description = """
            회차 정보와 질문별 득표수를 조회합니다.
            - phase: SCHEDULED(투표 시작 전) / VOTING / ANSWERING / REVEALED
            - revealEndAt: 답변 공개 마감 시각. 공개 마감이 없으면 null 입니다. 공개 마감이 지나도 phase 는 REVEALED 입니다.
            - 투표 종료 후 미선정 상태이면 단독 최다 득표 질문을 자동 선정하여 저장합니다.
            - needsSelection: 투표 종료 후 자동 선정을 거쳐도 최종 질문이 없으면 true 입니다. 최종 질문을 직접 지정해야 합니다.
            - questions 는 등록 순서(questionId 오름차순)입니다.
            """
    )
    @GetMapping("/rounds/{roundId}")
    public ResponseEntity<SopmodamRoundDetailResponse> getRound(
        @Parameter(description = "어드민 키", required = true)
        @RequestHeader(value = "admin-key", required = false) String adminKey,
        @PathVariable("roundId") Long roundId
    ) {
        adminKeyValidator.validate(adminKey);
        return ResponseEntity.status(HttpStatus.OK).body(sopmodamAdminService.getRound(roundId));
    }

    @Operation(
        summary = "솝모담 최종 질문 지정 API",
        description = """
            투표 결과 동률이 발생하거나 자동 선정된 질문을 변경할 때 운영자가 최종 질문을 직접 지정합니다.
            - 답변 모집 기간(ANSWERING)에만 지정할 수 있습니다. 투표 미종료(400) / 공개 단계(400).
            - 이미 답변이 존재하는 회차는 변경할 수 없습니다(409).
            - 지정한 질문 ID를 회차의 selectedQuestionId에 저장합니다. 질문별 isSelected도 함께 갱신합니다.
            - 404: 회차 없음("존재하지 않는 솝모담 회차입니다.") / 질문 없음("해당 회차에 존재하지 않는 질문입니다.")
            - 응답은 회차 상세 조회와 같은 형식입니다.
            """
    )
    @PutMapping("/rounds/{roundId}/selected-question")
    public ResponseEntity<SopmodamRoundDetailResponse> selectQuestion(
        @Parameter(description = "어드민 키", required = true)
        @RequestHeader(value = "admin-key", required = false) String adminKey,
        @PathVariable("roundId") Long roundId,
        @RequestBody @Valid SopmodamSelectQuestionRequest request
    ) {
        adminKeyValidator.validate(adminKey);
        return ResponseEntity.status(HttpStatus.OK).body(sopmodamAdminService.selectQuestion(roundId, request.questionId()));
    }

    @Operation(
        summary = "솝모담 답변 전체 조회 API (어드민)",
        description = """
            해당 회차의 답변을 모두 조회합니다. phase 제한 없음.
            - 투표 종료 후 미선정 상태이면 단독 최다 득표 질문을 자동 선정하여 저장하고, 회차의 질문 ID로 조회합니다.
            - 최종 질문이 선정되지 않았으면 400 입니다.
            - answers 는 updatedAt 오름차순, id 오름차순입니다.
            - writer.generation/part: 마지막 활동 기수 기준입니다.
            """
    )
    @GetMapping("/rounds/{roundId}/answers")
    public ResponseEntity<SopmodamAnswerListResponse> getAnswers(
        @Parameter(description = "어드민 키", required = true)
        @RequestHeader(value = "admin-key", required = false) String adminKey,
        @PathVariable("roundId") Long roundId
    ) {
        adminKeyValidator.validate(adminKey);
        return ResponseEntity.status(HttpStatus.OK).body(sopmodamAdminService.getAnswers(roundId));
    }

    @Operation(
        summary = "솝모담 알림 대상 CSV 추출 API",
        description = """
            솝모담 장려 알림을 보낼 사용자 ID 를 CSV 파일로 내려줍니다. 요청 시점 기준으로 계산하므로 발송 직전에 받아야 합니다.
            - type
              - NOT_VOTED: 투표 미참여 활동기수. 활동 YB·OB 중 이 회차에 투표하지 않은 사용자. 투표 기간(VOTING)에만 받을 수 있습니다(400).
              - ANSWER_TARGET: 경험담 작성 대상. 활동 OB 와 34기 이후 명예기수. 단계 제한이 없습니다.
              - NOT_ANSWERED: 경험담 미작성. ANSWER_TARGET 중 이 회차에 답변하지 않은 사용자. 답변 모집 기간(ANSWERING)에만 받을 수 있습니다(400).
            - 사용자 유형은 회차의 기수 기준으로 판단합니다. users 테이블에 없는 사용자는 제외합니다.
            - 형식: 첫 줄 user_id, 이후 한 줄에 "{userId}," 하나씩, userId 오름차순. 대상이 없으면 헤더만 내려갑니다.
            - Platform 조회에 실패하거나 기수별 검색 결과를 모두 가져오지 못하면 500 입니다.
            """
    )
    @GetMapping("/rounds/{roundId}/notification-targets")
    public ResponseEntity<String> getNotificationTargets(
        @Parameter(description = "어드민 키", required = true)
        @RequestHeader(value = "admin-key", required = false) String adminKey,
        @PathVariable("roundId") Long roundId,
        @RequestParam("type") SopmodamNotificationTargetType type
    ) {
        adminKeyValidator.validate(adminKey);
        List<Long> userIds = sopmodamAdminService.getNotificationTargetIds(roundId, type);
        String fileName = NotificationTargetCsvUtil.toFileName(roundId, type, LocalDateTime.now(KST));
        return ResponseEntity.status(HttpStatus.OK)
            .contentType(TEXT_CSV)
            .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment().filename(fileName).build().toString())
            .body(NotificationTargetCsvUtil.toCsv(userIds));
    }

    @Operation(
        summary = "솝모담 회차 수정 API",
        description = """
            회차의 기수·주제·일정을 수정합니다. 질문은 이 API로 바꾸지 않습니다. 응답은 회차 상세 조회와 같은 형식입니다.
            - 모든 필드를 덮어씁니다. 바꾸지 않을 필드도 기존 값을 그대로 보내야 합니다.
            - 회차 생성과 같은 일정 순서 검증(400)과 겹침 검사(409)를 합니다. 수정하는 회차 자신과는 겹침 검사를 하지 않습니다.
            - 투표가 시작된 뒤에는 voteStartAt, 투표가 끝난 뒤에는 voteEndAt 을 바꿀 수 없습니다(400).
            - revealEndAt(답변 공개 마감)은 선택입니다. 값이 있으면 answerEndAt 보다 늦어야 합니다(400). 보내지 않으면 공개 마감이 지워집니다.
              단계와 관계없이 바꿀 수 있어, 공개가 끝난 회차의 공개를 다시 열거나 지난 시각으로 바로 닫을 수 있습니다.
            """
    )
    @PutMapping("/rounds/{roundId}")
    public ResponseEntity<SopmodamRoundDetailResponse> updateRound(
        @Parameter(description = "어드민 키", required = true)
        @RequestHeader(value = "admin-key", required = false) String adminKey,
        @PathVariable("roundId") Long roundId,
        @RequestBody @Valid SopmodamRoundUpdateRequest request
    ) {
        adminKeyValidator.validate(adminKey);
        return ResponseEntity.status(HttpStatus.OK).body(sopmodamAdminService.updateRound(roundId, request));
    }

    @Operation(
        summary = "솝모담 질문 추가 API",
        description = """
            회차에 투표 후보 질문을 추가합니다. 응답은 회차 상세 조회와 같은 형식입니다.
            - 투표가 시작되기 전(phase = SCHEDULED)에만 추가할 수 있습니다. voteStartAt 정각부터는 400 입니다.
            - 질문은 255자 이하이며, 앞뒤 공백을 제거한 뒤 검증·저장합니다.
            """
    )
    @PostMapping("/rounds/{roundId}/questions")
    public ResponseEntity<SopmodamRoundDetailResponse> addQuestion(
        @Parameter(description = "어드민 키", required = true)
        @RequestHeader(value = "admin-key", required = false) String adminKey,
        @PathVariable("roundId") Long roundId,
        @RequestBody @Valid SopmodamQuestionCreateRequest request
    ) {
        adminKeyValidator.validate(adminKey);
        return ResponseEntity.status(HttpStatus.CREATED).body(sopmodamAdminService.addQuestion(roundId, request));
    }

    @Operation(
        summary = "솝모담 질문 수정 API",
        description = """
            투표 후보 질문의 내용을 수정합니다. 응답은 질문이 속한 회차의 상세 조회와 같은 형식입니다.
            - 투표가 시작되기 전(phase = SCHEDULED)에만 수정할 수 있습니다. voteStartAt 정각부터는 400 입니다.
            - 질문은 255자 이하이며, 앞뒤 공백을 제거한 뒤 검증·저장합니다.
            """
    )
    @PutMapping("/questions/{questionId}")
    public ResponseEntity<SopmodamRoundDetailResponse> updateQuestion(
        @Parameter(description = "어드민 키", required = true)
        @RequestHeader(value = "admin-key", required = false) String adminKey,
        @PathVariable("questionId") Long questionId,
        @RequestBody @Valid SopmodamQuestionUpdateRequest request
    ) {
        adminKeyValidator.validate(adminKey);
        return ResponseEntity.status(HttpStatus.OK).body(sopmodamAdminService.updateQuestion(questionId, request));
    }

    @Operation(
        summary = "솝모담 질문 삭제 API",
        description = """
            투표 후보 질문을 삭제합니다. 응답은 질문이 속한 회차의 상세 조회와 같은 형식입니다.
            - 투표가 시작되기 전(phase = SCHEDULED)에만 삭제할 수 있습니다. voteStartAt 정각부터는 400 입니다.
            - 남은 질문 수와 관계없이 삭제할 수 있습니다. 마지막 질문도 삭제할 수 있습니다.
            """
    )
    @DeleteMapping("/questions/{questionId}")
    public ResponseEntity<SopmodamRoundDetailResponse> deleteQuestion(
        @Parameter(description = "어드민 키", required = true)
        @RequestHeader(value = "admin-key", required = false) String adminKey,
        @PathVariable("questionId") Long questionId
    ) {
        adminKeyValidator.validate(adminKey);
        return ResponseEntity.status(HttpStatus.OK).body(sopmodamAdminService.deleteQuestion(questionId));
    }
}
