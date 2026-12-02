package com.quantaedge.api;

import static org.junit.jupiter.api.Assertions.*;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.ObjectMapper;
import java.util.List;
import java.util.Map;

class QuestionAnswerServiceTest {
  private final QuestionAnswerService service=new QuestionAnswerService(new ObjectMapper());

  @Test void optionIsGraded(){
    var e=service.evaluate("{\"kind\":\"OPTION\",\"value\":\"B\"}","B");
    assertTrue(e.autoGraded()); assertTrue(e.correct());
  }

  @Test void importedOptionAnswerPayloadObjectIsGradedLikeLegacyEncodedJson(){
    var objectPayload=service.evaluate(Map.of("kind","OPTION","value","D"),"D");
    assertTrue(objectPayload.autoGraded());
    assertTrue(objectPayload.correct());

    var incorrectObjectPayload=service.evaluate(Map.of("kind","OPTION","value","D"),"A");
    assertTrue(incorrectObjectPayload.autoGraded());
    assertFalse(incorrectObjectPayload.correct());
  }

  @Test void numericToleranceWorks(){
    var e=service.evaluate("{\"kind\":\"NUMERIC\",\"value\":\"10.0\",\"tolerance\":\"0.1\"}","10.05");
    assertTrue(e.autoGraded()); assertTrue(e.correct());
  }

  @Test void malformedNumericAnswerKeyRequiresReviewInsteadOfMarkingEveryResponseIncorrect(){
    var invalidExpected=service.evaluate("{\"kind\":\"NUMERIC\",\"value\":\"ten\"}","10");
    assertFalse(invalidExpected.autoGraded());
    assertNull(invalidExpected.correct());

    var negativeTolerance=service.evaluate("{\"kind\":\"NUMERIC\",\"value\":\"10\",\"tolerance\":\"-1\"}","10");
    assertFalse(negativeTolerance.autoGraded());
    assertNull(negativeTolerance.correct());

    var studentEnteredText=service.evaluate("{\"kind\":\"NUMERIC\",\"value\":\"10\"}","ten");
    assertTrue(studentEnteredText.autoGraded());
    assertFalse(studentEnteredText.correct());
  }

  @Test void orderRequiresExactSequence(){
    var e=service.evaluate("{\"kind\":\"ORDER\",\"value\":[\"B\",\"C\",\"A\"]}", "[\"B\",\"C\",\"A\"]");
    assertTrue(e.autoGraded()); assertTrue(e.correct());
  }

  @Test void multiSelectIsGradedWithoutDependingOnSelectionOrder(){
    var correct=service.evaluate(
        "{\"kind\":\"MULTI_OPTION\",\"value\":[\"A\",\"C\"]}",
        "[\"C\",\"A\"]");
    assertTrue(correct.autoGraded());
    assertTrue(correct.correct());

    var missingChoice=service.evaluate(
        "{\"kind\":\"MULTI_OPTION\",\"value\":[\"A\",\"C\"]}",
        "[\"A\"]");
    assertTrue(missingChoice.autoGraded());
    assertFalse(missingChoice.correct());

    var extraChoice=service.evaluate(
        "{\"kind\":\"MULTI_OPTION\",\"value\":[\"A\",\"C\"]}",
        "[\"A\",\"B\",\"C\"]");
    assertTrue(extraChoice.autoGraded());
    assertFalse(extraChoice.correct());
  }

  @Test void orderQuestionRemainsSequenceSensitive(){
    var e=service.evaluate(
        "{\"kind\":\"ORDER\",\"value\":[\"A\",\"B\",\"C\"]}",
        "[\"C\",\"B\",\"A\"]");
    assertTrue(e.autoGraded());
    assertFalse(e.correct());
  }

  @Test void subjectiveQuestionRemainsUnGraded(){
    var e=service.evaluate("{}", "anything");
    assertFalse(e.autoGraded()); assertNull(e.correct());
  }

  @Test void orderAnswersAreSerializedAsValidJsonForPersistence(){
    assertEquals("[\"A\",\"B\",\"C\"]", service.serializeForPersistence(List.of("A","B","C")));
  }

  @Test void matchAnswersAreSerializedAsJsonInsteadOfJavaMapSyntax(){
    String persisted=service.serializeForPersistence(Map.of("1","A"));
    assertEquals("{\"1\":\"A\"}",persisted);
  }

  @Test void plainTextAnswersRemainReadableWhenPersisted(){
    assertEquals("7.5",service.serializeForPersistence(" 7.5 "));
  }

  @Test void incorrectAnswerDoesNotBecomeCorrect(){
    var e=service.evaluate("{\"kind\":\"OPTION\",\"value\":\"A\"}","B");
    assertTrue(e.autoGraded()); assertFalse(e.correct());
  }
}
