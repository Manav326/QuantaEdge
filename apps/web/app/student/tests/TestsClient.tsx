'use client';


import { apiFetch } from '../../components/apiClient';
import { translateUi } from '../../i18n/catalog';
import { UiText } from '../../i18n/useUiTranslation';
import { LocaleText, useLocale } from '../../components/LanguageProvider';
import PremiumPagination from '../../components/PremiumPagination';
import AnswerFeedback from '../../components/AnswerFeedback';
import Link from 'next/link';
import { useCallback, useEffect, useMemo, useRef, useState } from 'react';
import { useRouter, useSearchParams } from 'next/navigation';
import { formatUserTimestamp } from '../../components/formatUserTimestamp';
import styles from './Tests.module.css';
import { useStudentCourseScope } from '../CourseScope';
import InstitutionCourseSubjectScope from '../InstitutionCourseSubjectScope';
import StudentEmptyState from '../components/StudentEmptyState';

type AssessmentCard = {
  assessment_id:number;test_id?:string|null;title:string;description?:string;duration_minutes:number;max_attempts:number;
  attempts_used:number;question_count:number;max_score:number;subject_code?:string|null;subject_name?:string|null;
  assessment_type?:string;scoring_policy_code?:string;is_generated?:boolean;chapter_name?:string|null;in_progress_attempt_id?:number|null;latest_result_attempt_id?:number|null;
};
type AttemptQuestion = {
  attemptQuestionId:number;answerId:number;question_type:string;prompt:string;explanation?:string;
  prompt_content_kind?:'PROSE'|'CODE'|'MATHEMATICAL'|'MIXED';code_line_indices?:number[];math_line_indices?:number[];
  stimulus_id?:string|null;stimulus?:string;stimulus_content_kind?:'PROSE'|'CODE'|'MATHEMATICAL'|'MIXED';
  stimulus_code_line_indices?:number[];stimulus_math_line_indices?:number[];
  stimulus_source_languages?:Record<string,string>;native_language_only?:boolean;
  native_source_language?:'en'|'hi'|'ur'|'bn';content_language_policy?:'NATIVE_SOURCE_ONLY'|'BILINGUAL_SOURCE_VARIANTS';
  question_set_id?:string|null;question_set_type?:'PASSAGE';incorrect_marks?:number|string|null;
  options:Array<{key:string;label:string;notAttempted?:boolean;content_kind?:'PROSE'|'CODE'|'MATHEMATICAL'|'MIXED';code_line_indices?:number[];math_line_indices?:number[]}>;
  answer:any;answerStatus:string;maxMarks:number|string;
  section_code?:string;section_result_policy?:'SCORED'|'QUALIFYING_ONLY'|'PRACTICE_ONLY';
  topic?:string|string[];topic_tags?:string[];subtopic?:string;subtopic_tags?:string[];difficulty?:string;
  isCorrect?:boolean|null;isNotAttempted?:boolean;isBlank?:boolean;isDeletedQuestion?:boolean;awardedMarks?:number|string|null;penaltyMarks?:number|string|null;
  teacherFeedback?:string|null;translated?:boolean;correctAnswer?:{kind?:string;value?:any}|null;
};
type SectionResult = {
  section_code:string;section_name?:string;result_policy:'SCORED'|'QUALIFYING_ONLY'|'PRACTICE_ONLY';
  question_count:number;correct_count:number;incorrect_count:number;unanswered_count:number;blank_count?:number;not_attempted_count?:number;
  max_score:number|string;earned_marks:number|string;penalty_marks:number|string;net_score:number|string;
};
type Attempt = {
  attempt_id:number;assessment_id:number;test_id?:string|null;course_id?:number|null;attempt_number:number;status:string;started_at:string;deadline_at:string;
  submitted_at?:string|null;released_at?:string|null;assessment_title:string;subject_name:string;chapter_name?:string|null;
  questions:AttemptQuestion[];resultReleased:boolean;translation_complete?:boolean;
  final_score?:number|string|null;auto_score?:number|string|null;penalty_score?:number|string|null;
  negative_marking_fraction?:number|string;max_score:number|string;
  scoring_policy_code?:string;scoring_policy_version?:number;
  merit_score?:number|string|null;merit_max_score?:number|string|null;
  language_qualifying_score?:number|string;language_qualifying_max_score?:number|string;
  language_minimum_score?:number|string;language_minimum_percent?:number|string;language_qualifies?:boolean;
  category_minimums?:Array<{category_code:string;label:string;minimum_percent:number|string;minimum_marks?:number|string;denominator_marks?:number|string;domicile_note?:string}>;
  category_minimums_basis_note?:string;result_policy_note?:string;
  section_results?:SectionResult[];qualifying_sections?:SectionResult[];practice_only_sections?:SectionResult[];
};
type ResultAttempt = {attempt_id:number;attempt_number:number;status:string;submitted_at?:string|null;released_at?:string|null;final_score:number|string;max_score:number|string;scoring_policy_code?:string|null};
type Result = {attempt_id:number;assessment_id:number;test_id?:string|null;attempt_number:number;status:string;submitted_at:string;released_at:string;final_score:number|string;max_score:number|string;scoring_policy_code?:string|null;best_score?:number|string;attempt_count?:number;attempts?:ResultAttempt[];assessment_title:string;assessment_type?:string;subject_name:string;chapter_name?:string|null;question_count:number};
type IncorrectPracticeProgress = {attempt_question_id:number;practiceable:boolean;practice_count:number|string;last_correct?:boolean|null;ever_correct?:boolean;last_practiced_at?:string|null};
type TopicMetric = {topic:string;question_count:number;correct_count:number;incorrect_count:number;unanswered_count:number;not_attempted_count:number;unscored_count:number;max_marks:number;earned_marks:number;penalty_marks:number;net_marks:number;accuracy_percent:number|null};
type CertificateEligibility = {
  attempt_id:number;eligible:boolean;eligibility_reason?:string|null;certificate_id?:number|null;
  course_id?:number|null;course_name?:string|null;program_id?:number|null;
  certificate_number?:string|null;certificate_status?:string|null;pass_threshold_percent?:number|string;
  class_code?:string;subject_code?:string;subject_name?:string;
};


function metricLabels(value:any):string[]{
  const values=Array.isArray(value)?value:[value];
  return [...new Set(values.map(item=>String(item??'').trim()).filter(Boolean))];
}
function primaryQuestionTopic(question:AttemptQuestion):string{
  return metricLabels(question.topic)[0]||metricLabels(question.topic_tags)[0]||'Uncategorised';
}
function secondaryQuestionTopics(question:AttemptQuestion):string[]{
  return [...new Set([...metricLabels(question.subtopic),...metricLabels(question.subtopic_tags)])];
}
function emptyPracticeResponse(value:any):boolean{
  if(value===null||value===undefined||value==='')return true;
  if(Array.isArray(value))return value.length===0;
  if(typeof value==='object')return Object.keys(value).length===0;
  return false;
}
function buildTopicMetrics(questions:AttemptQuestion[],secondary=false):TopicMetric[]{
  const grouped=new Map<string,TopicMetric>();
  for(const question of questions){
    if(question.section_result_policy&&question.section_result_policy!=='SCORED')continue;
    if(!question.section_result_policy&&String(question.section_code||'').toUpperCase()==='LANGUAGE_QUALIFYING')continue;
    const labels=secondary?secondaryQuestionTopics(question):[primaryQuestionTopic(question)];
    for(const topic of labels){
      const metric=grouped.get(topic)||{
        topic,question_count:0,correct_count:0,incorrect_count:0,unanswered_count:0,not_attempted_count:0,unscored_count:0,
        max_marks:0,earned_marks:0,penalty_marks:0,net_marks:0,accuracy_percent:null
      };
      metric.question_count++;
      if(question.isNotAttempted===true)metric.not_attempted_count++;
      else if(question.isCorrect===true)metric.correct_count++;
      else if(question.isCorrect===false)metric.incorrect_count++;
      else if(question.isBlank===true||emptyPracticeResponse(question.answer))metric.unanswered_count++;
      else metric.unscored_count++;
      metric.max_marks+=Number(question.maxMarks)||0;
      metric.earned_marks+=Number(question.awardedMarks)||0;
      metric.penalty_marks+=Number(question.penaltyMarks)||0;
      metric.net_marks=metric.earned_marks-metric.penalty_marks;
      const graded=metric.correct_count+metric.incorrect_count;
      metric.accuracy_percent=graded?Math.round(metric.correct_count/graded*1000)/10:null;
      grouped.set(topic,metric);
    }
  }
  return [...grouped.values()].sort((left,right)=>{
    const leftAccuracy=left.accuracy_percent??101;
    const rightAccuracy=right.accuracy_percent??101;
    return leftAccuracy-rightAccuracy||right.incorrect_count-left.incorrect_count||left.topic.localeCompare(right.topic);
  });
}

function certificateTrackName(code: string | undefined, name: string | undefined, language: string) {
  const normalized = String(code || '').trim().toLowerCase();
  if (['maths', 'math', 'mathematics'].includes(normalized)) return language === 'hi' ? 'गणित' : 'Mathematics';
  if (normalized === 'science') return language === 'hi' ? 'विज्ञान' : 'Science';
  return name || code || '';
}

type LeaderboardEntry = {
  rank:number;
  student_name:string;
  score:number|string;
  max_score:number|string;
  time_taken_seconds:number;
  is_current_student:boolean;
};
type LeaderboardData = {
  assessment_id:number;
  assessment_title:string;
  max_score:number|string;
  participant_count:number;
  items:LeaderboardEntry[];
  current_student:LeaderboardEntry|null;
  ranking_criteria?:string[];
};

async function api(url:string,init:RequestInit={}) {
  const headers=new Headers(init.headers||{});
  headers.set('X-QE-Workspace','STUDENT');
  if(init.body)headers.set('Content-Type','application/json');
  const response=await apiFetch(url,{...init,headers,credentials:'same-origin',cache:'no-store'});
  const raw=await response.text();let body:any={};
  try{body=raw?JSON.parse(raw):{}}catch{body={message:raw}}
  if(!response.ok){if(response.status===401||response.status===403)throw Object.assign(new Error('Student sign-in is required.'),{auth:true});throw new Error(body.detail||body.message||body.error||('Request failed ('+response.status+')'));}
  return body;
}
function answerText(value:any){if(value===null||value===undefined)return '';if(typeof value==='string')return value;try{return JSON.stringify(value)}catch{return String(value)}}
function fmtDate(value?:string|null){return formatUserTimestamp(value)}
function clock(seconds:number){const safe=Math.max(0,seconds);return String(Math.floor(safe/60)).padStart(2,'0')+':'+String(safe%60).padStart(2,'0')}

function answerValues(value:any):string[]{
  if(value===null||value===undefined||value==='')return [];
  if(Array.isArray(value))return value.flatMap(answerValues);
  if(typeof value==='object'){
    if(Object.prototype.hasOwnProperty.call(value,'kind')&&Object.prototype.hasOwnProperty.call(value,'value'))return answerValues(value.value);
    return Object.values(value).flatMap(answerValues);
  }
  const text=String(value).trim();
  if(!text)return [];
  if((text.startsWith('[')&&text.endsWith(']'))||(text.startsWith('{')&&text.endsWith('}'))){
    try{const parsed=JSON.parse(text);if(parsed!==value)return answerValues(parsed);}catch{}
  }
  return [text];
}
function correctOptionKeys(question:AttemptQuestion):string[]{
  if(!question.correctAnswer?.value||!question.options?.length)return [];
  const values=new Set(answerValues(question.correctAnswer.value));
  return question.options.filter(option=>values.has(String(option.key))).map(option=>String(option.key));
}
function correctAnswerText(question:AttemptQuestion):string{
  const payload=question.correctAnswer;
  if(!payload||payload.value===null||payload.value===undefined)return '';
  const kind=String(payload.kind||'').toUpperCase();
  if(kind==='OPTION'||kind==='MULTI_OPTION'){
    const values=answerValues(payload.value);
    return values.map(value=>{
      const option=question.options?.find(item=>String(item.key)===value);
      return option?String(option.key)+'. '+option.label:value;
    }).join(', ');
  }
  return answerText(payload.value);
}
function StimulusContent({question}:{question:AttemptQuestion}) {
  const {locale}=useLocale();
  const text=question.stimulus;
  if(typeof text!=='string'||!text.trim())return null;
  const title=locale==='english'?'Shared source passage':'मूल प्रश्नपत्र का साझा गद्यांश';
  const sourceLabel=question.native_language_only
    ?(locale==='english'?'Original source language; not translated':'मूल भाषा; अनुवाद नहीं किया गया')
    :'';
  const structured=question.stimulus_content_kind==='CODE'||question.stimulus_content_kind==='MATHEMATICAL';
  return <aside className={styles.questionStimulus} aria-label={title}>
    <header className={styles.questionStimulusHeader}>
      <strong>{title}</strong>
      {sourceLabel&&<span>{sourceLabel}</span>}
    </header>
    {structured
      ?<pre className={styles.stimulusCodeBlock}><code>{text}</code></pre>
      :<div className={styles.stimulusText}>{text}</div>}
  </aside>;
}

type QuestionContentProps={
  question:AttemptQuestion;response:any;review?:boolean;disabled?:boolean;onAnswer?:(value:any)=>void;
};
function QuestionContent({question,response,review=false,disabled=false,onAnswer}:QuestionContentProps){
  const {locale}=useLocale();
  const t=(english:string,hindi:string)=>locale==='english'?english:hindi;
  const readOnly=disabled||review||question.isDeletedQuestion===true;
  const selectedKeys=new Set(question.isDeletedQuestion?[]:answerValues(response));
  const rightKeys=new Set(correctOptionKeys(question));
  const hasOptions=Array.isArray(question.options)&&question.options.length>0;
  const answerTone=review?(question.isCorrect===true?styles.answerFieldCorrect:question.isCorrect===false?styles.answerFieldIncorrect:styles.answerFieldNeutral):'';
  const correctText=review?correctAnswerText(question):'';
  function renderSourceText(value:string,kind?:'PROSE'|'CODE'|'MATHEMATICAL'|'MIXED',codeLineIndices:number[]=[],mathLineIndices:number[]=[]){
    const lines=String(value??'').split(/\r?\n/);
    const codeLines=new Set(codeLineIndices);
    const mathLines=new Set(mathLineIndices);
    if((kind==='CODE'||kind==='MATHEMATICAL')&&codeLines.size===0&&mathLines.size===0)
      return <pre className={styles.questionCodeBlock}><code>{value}</code></pre>;
    if(codeLines.size===0&&mathLines.size===0)return <div className={styles.questionPromptText}>{value}</div>;
    const grouped:Array<{kind:'code'|'math'|'prose';lines:string[]}>=[];
    lines.forEach((line,lineIndex)=>{
      const lineKind: 'code'|'math'|'prose'=codeLines.has(lineIndex)?'code':mathLines.has(lineIndex)?'math':'prose';
      const last=grouped[grouped.length-1];
      if(last&&last.kind===lineKind)last.lines.push(line);
      else grouped.push({kind:lineKind,lines:[line]});
    });
    return <div className={styles.questionPromptBody}>{grouped.map((chunk,chunkIndex)=>chunk.kind!=='prose'
      ?<pre key={chunkIndex} className={styles.questionCodeBlock}><code>{chunk.lines.join('\n')}</code></pre>
      :<div key={chunkIndex} className={styles.questionPromptText}>{chunk.lines.join('\n')}</div>)}</div>;
  }
  return <>
    {question.isDeletedQuestion&&<div className={styles.deletedQuestionNotice} role="status" aria-label={t('Deleted question, read only','हटाया गया प्रश्न, केवल पढ़ने के लिए')}>
      <strong>{t('DELETED','हटाया गया')}</strong>
      <span>{t('This question was deleted in the adopted final answer key. The original question and options are shown for reference only.','अंतिम स्वीकृत उत्तर-कुंजी में यह प्रश्न हटाया गया है। मूल प्रश्न और विकल्प केवल संदर्भ के लिए दिखाए गए हैं।')}</span>
    </div>}
    {question.prompt_content_kind==='CODE'||question.prompt_content_kind==='MATHEMATICAL'||
      (question.code_line_indices?.length||0)>0||(question.math_line_indices?.length||0)>0
      ?renderSourceText(question.prompt,question.prompt_content_kind,question.code_line_indices||[],question.math_line_indices||[])
      :<h2 className={styles.questionPromptText}>{question.prompt}</h2>}
    {hasOptions&&<div className={styles.options}>{question.options.map(option=>{
      const key=String(option.key);
      const chosen=!question.isDeletedQuestion&&selectedKeys.has(key);
      const correct=rightKeys.has(key);
      const wrongChosen=review&&chosen&&question.isCorrect===false;
      const tone=wrongChosen?styles.optionIncorrect:review&&(correct||(chosen&&question.isCorrect===true))?styles.optionCorrect:review&&chosen?styles.optionNeutral:'';
      const hint=review&&chosen&&question.isNotAttempted?t('E selected · zero marks, no penalty','E चुना · शून्य अंक, कोई कटौती नहीं')
        :review&&chosen&&correct?translateUi(locale, 'legacy.web.your.answer.correct.answer.e22f5a2c')
        :review&&chosen&&question.isCorrect===false?translateUi(locale, 'legacy.web.your.recorded.answer.incorrect.f3522066')
        :review&&chosen&&question.isCorrect===true?translateUi(locale, 'legacy.web.your.recorded.answer.correct.d15f6d71')
        :review&&chosen?translateUi(locale, 'legacy.web.your.recorded.answer.a7e68292')
        :review&&correct?translateUi(locale, 'legacy.web.correct.answer.2a6f5308'):'';
      const optionLabel=option.notAttempted?t('Not Attempted (E)','प्रयास नहीं किया (E)'):option.label;
      return <label key={option.key} className={[styles.option,!review&&chosen?styles.optionSelected:'',tone,question.isDeletedQuestion?styles.deletedOption:''].filter(Boolean).join(' ')}>
        <input type="radio" name={'question-'+question.attemptQuestionId} value={key} checked={chosen} disabled={readOnly} onChange={()=>{if(!readOnly)onAnswer?.(option.key);}}/>
        <span className={styles.optionKey}>{option.key}</span>
        <div className={styles.optionText}>{(option.content_kind==='CODE'||option.content_kind==='MATHEMATICAL'||
          (option.code_line_indices?.length||0)>0||(option.math_line_indices?.length||0)>0)
          ?<pre className={styles.optionCodeBlock}><code>{option.label}</code></pre>
          :optionLabel}{hint&&<small className={wrongChosen?styles.optionHintIncorrect:correct||question.isCorrect===true?styles.optionHintCorrect:styles.optionHintNeutral}>{hint}</small>}</div>
        {review&&(chosen||correct)&&<span className={styles.optionOutcome}
          aria-label={wrongChosen?translateUi(locale, 'legacy.web.incorrect.answer.e6b805c5'):correct?translateUi(locale, 'legacy.web.correct.answer.2a6f5308'):question.isCorrect===true?translateUi(locale, 'legacy.web.correct.d01db0a2'):translateUi(locale, 'legacy.web.recorded.answer.02081560')}>
          {wrongChosen?'!':correct||question.isCorrect===true?'✓':'i'}
        </span>}
      </label>;
    })}</div>}
    {!hasOptions&&<label className={[styles.answerField,review?answerTone:''].filter(Boolean).join(' ')}>
      <span>{question.question_type==='NUMERICAL'?translateUi(locale, 'legacy.web.your.numerical.answer.27c93cf9'):translateUi(locale, 'legacy.web.your.answer.d70be76f')}</span>
      {question.question_type==='INPUT'||question.question_type==='NUMERICAL'
        ?<input value={answerText(response)} disabled={readOnly} type={question.question_type==='NUMERICAL'?'number':'text'} onChange={event=>{if(!readOnly)onAnswer?.(event.target.value);}}
          placeholder={translateUi(locale, 'legacy.web.type.your.answer.here.a5f3d012')}/>
        :<textarea value={answerText(response)} disabled={readOnly} rows={6} onChange={event=>{if(!readOnly)onAnswer?.(event.target.value);}}
          placeholder={['MATCH','ORDER','CASE_BASED','ASSERTION_REASON'].includes(question.question_type)
            ?translateUi(locale, 'legacy.web.write.your.answer.or.reasoning.clearly.f91bcdfd')
            :translateUi(locale, 'legacy.web.enter.your.answer.here.d508c830')}/>}
      {!review&&<small>{['INPUT','SHORT_ANSWER','LONG_ANSWER','CASE_BASED','SOURCE_BASED','DIAGRAM','MAP','ASSERTION_REASON','MATCH','ORDER'].includes(question.question_type)
        ?translateUi(locale, 'legacy.web.this.response.is.sent.for.staff.checki.78ad3ada')
        :''}</small>}
    </label>}
    {review&&correctText&&(!hasOptions||rightKeys.size===0)&&<div className={styles.correctAnswerBox}>
      <strong>{translateUi(locale, 'legacy.web.correct.answer.2a6f5308')}</strong><span>{correctText}</span>
    </div>}
  </>;
}
function finiteMarkValue(value:any):number|null{
  if(value===null||value===undefined||String(value).trim()==='')return null;
  const number=Number(value);
  return Number.isFinite(number)?number:null;
}
function formatMarkAmount(value:number):string{
  const rounded=Math.round(value*100)/100;
  if(Math.abs(rounded)<0.0005)return '0';
  const amount=String(Math.abs(rounded));
  return (rounded<0?'−':'+')+amount;
}
function questionTypeLabel(questionType:string,locale:string):string{
  const labels:Record<string,[string,string]>={
    MCQ:['MCQ','बहुविकल्पीय'],TRUE_FALSE:['True/false','सही/गलत'],
    INFERENCE:['Inference','अनुमान'],INPUT:['Input','लिखित उत्तर'],NUMERICAL:['Numerical','संख्यात्मक'],
    SHORT_ANSWER:['Short answer','लघु उत्तरीय'],LONG_ANSWER:['Long answer','दीर्घ उत्तरीय'],
    CASE_BASED:['Case-based','केस आधारित'],SOURCE_BASED:['Source-based','स्रोत आधारित'],
    DIAGRAM:['Diagram','आरेख'],MAP:['Map','मानचित्र'],ASSERTION_REASON:['Assertion/reason','कथन-कारण'],
    MATCH:['Match the following','मिलान'],ORDER:['Ordering','क्रम निर्धारण']
  };
  const key=String(questionType||'').toUpperCase();
  const value=labels[key];
  return value?(locale==='english'?value[0]:value[1]):String(questionType||'Question').replace(/_/g,' ').toLowerCase();
}
function questionMarkMetadata(question:AttemptQuestion,attempt:Attempt,locale:string){
  if(question.isDeletedQuestion){
    return {
      correctText:locale==='english'?'DELETED · Read-only':'हटाया गया · केवल पढ़ने के लिए',
      incorrectText:locale==='english'?'Paper-specific scoring treatment is reviewed separately':'प्रश्नपत्र का अंकन-नियम विषय-विशेषज्ञ द्वारा अलग से तय होगा'
    };
  }
  const correct=finiteMarkValue(question.maxMarks)??0;
  const plural=(value:number)=>Math.abs(value)===1?'mark':'marks';
  const correctText=locale==='english'
    ?'Correct '+formatMarkAmount(correct)+' '+plural(correct)
    :'सही उत्तर '+formatMarkAmount(correct)+' '+(Math.abs(correct)===1?'अंक':'अंक');
  if(attempt.scoring_policy_code==='BPSC_TRE_4_2026') {
    return {
      correctText,
      incorrectText:locale==='english'
        ?'Wrong or blank −1/3 mark · E skip 0'
        :'गलत या खाली −1/3 अंक · E चुनने पर 0'
    };
  }
  let incorrect=finiteMarkValue(question.incorrect_marks);
  if(incorrect===null){
    const fraction=finiteMarkValue(attempt.negative_marking_fraction);
    if(fraction!==null&&fraction>=0)incorrect=Math.round(-correct*fraction*100)/100;
  }
  const incorrectText=incorrect===null
    ?(locale==='english'?'Incorrect: not specified':'गलत उत्तर: निर्दिष्ट नहीं')
    :(locale==='english'
      ?'Incorrect '+formatMarkAmount(incorrect)+' '+plural(incorrect)
      :'गलत उत्तर '+formatMarkAmount(incorrect)+' '+(Math.abs(incorrect)===1?'अंक':'अंक'));
  return {correctText,incorrectText};
}
type QuestionSetItem={question:AttemptQuestion;number:number};
function QuestionMarkPolicy({question,attempt}:{question:AttemptQuestion;attempt:Attempt}){
  const {locale}=useLocale();
  const marks=questionMarkMetadata(question,attempt,locale);
  return <div className={styles.questionMarkPolicy} aria-label={locale==='english'?'Question type and marks':'प्रश्न प्रकार और अंक'}>
    <span className={styles.questionSetType}>{questionTypeLabel(question.question_type,locale)}</span>
    <span>{marks.correctText}</span>
    <span>{marks.incorrectText}</span>
  </div>;
}
function QuestionSetView({items,activeQuestionId,attempt,responses,disabled,review=false,onAnswer}:{
  items:QuestionSetItem[];activeQuestionId?:number;attempt:Attempt;responses:Record<number,any>;
  disabled:boolean;review?:boolean;onAnswer?:(question:AttemptQuestion,value:any)=>void;
}){
  const {locale}=useLocale();
  if(items.length<2)return null;
  const first=items[0].question;
  const activeItems=items.filter(({question})=>question.attemptQuestionId===activeQuestionId);
  const visibleItems=activeItems.length?activeItems:items.slice(0,1);
  return <section className={styles.questionSet} aria-label={locale==='english'?'Question Set':'प्रश्न समूह'}>
    <header className={styles.questionSetHeader}>
      <div><span className={styles.questionSetEyebrow}>{locale==='english'?'QUESTION SET':'प्रश्न समूह'}</span>
        <h3>{locale==='english'?'Question Set':'प्रश्न समूह'}</h3>
        <p>{locale==='english'?'One shared passage · group type:':'एक साझा गद्यांश · समूह प्रकार:'} <strong>PASSAGE</strong></p>
      </div>
      <span className={styles.questionSetRelationship}>{locale==='english'?'One-to-many relationship':'एक से अनेक प्रश्न'}<b>1 {locale==='english'?'passage':'गद्यांश'} → {items.length} {locale==='english'?'questions':'प्रश्न'}</b></span>
    </header>
    <StimulusContent question={first}/>
    <div className={styles.questionSetChildren}>
      {visibleItems.map(({question,number})=>{
        const marks=questionMarkMetadata(question,attempt,locale);
        const active=question.attemptQuestionId===activeQuestionId;
        const outcome=question.isCorrect===true?'correct':question.isCorrect===false?'incorrect':'ungraded';
        return <article id={'qe-question-'+question.attemptQuestionId} className={[styles.questionSetChild,active?styles.questionSetChildActive:''].filter(Boolean).join(' ')} key={question.attemptQuestionId}>
          <header className={styles.questionSetChildHeader}>
            <strong>{locale==='english'?'Question':'प्रश्न'} {number}</strong>
            <div className={styles.questionSetMarks}>
              <span className={styles.questionSetType}>{questionTypeLabel(question.question_type,locale)}</span>
              <span>{marks.correctText}</span>
              <span>{marks.incorrectText}</span>
              {review&&<span className={outcome==='correct'?styles.questionSetResultCorrect:outcome==='incorrect'?styles.questionSetResultIncorrect:styles.questionSetResultNeutral}>
                {outcome==='correct'?(locale==='english'?'Correct':'सही'):outcome==='incorrect'?(locale==='english'?'Incorrect':'गलत'):(locale==='english'?'Reviewed':'समीक्षित')} · {Number(question.awardedMarks??0)} / {Number(question.maxMarks??0)} {locale==='english'?'marks':'अंक'}
              </span>}
            </div>
          </header>
          <QuestionContent question={question} response={responses[question.attemptQuestionId]??question.answer??''} disabled={disabled} review={review}
            onAnswer={value=>onAnswer?.(question,value)}/>
          {review&&<AnswerFeedback
            outcome={outcome}
            title={question.isCorrect===true?'✓ '+(locale==='english'?'Correct':'सही'):question.isCorrect===false?'✕ '+(locale==='english'?'Incorrect':'गलत'):(locale==='english'?'Answer reviewed':'उत्तर की समीक्षा हुई')}
            message={<>{locale==='english'?'Marks':'अंक'}: {question.awardedMarks??0} / {question.maxMarks}{question.teacherFeedback?<> · {question.teacherFeedback}</>:null}</>}
            explanation={question.explanation||undefined}
            explanationLabel={locale==='english'?'Explanation':'व्याख्या'}
          />}
        </article>;
      })}
    </div>
  </section>;
}

export default function TestsClient(){
  const router=useRouter();
  const searchParams=useSearchParams();
  const rawCourseId=(searchParams.get('courseId')||'').trim();
  const requestedCourseId=rawCourseId
    ? (/^\d+$/.test(rawCourseId)&&Number(rawCourseId)>0?Number(rawCourseId):rawCourseId)
    : null;
  const {courses,activeCourse,courseId,selectCourse,loadingCourses,courseError}=useStudentCourseScope(requestedCourseId);
  const assessmentOnlyCourse = activeCourse?.course_type_code === 'ASSESSMENT'
    || activeCourse?.delivery_mode === 'ASSESSMENT_ONLY';
  const {locale, learningLanguage, certificateLanguage}=useLocale();
  const language=learningLanguage;
  const uiLanguage=locale==='english'?'en':'hi';
  const t=(english:string,hindi:string)=>locale==='english'?english:hindi;
  const [tests,setTests]=useState<AssessmentCard[]>([]);
  const [testsPage,setTestsPage]=useState(0);
  const [testsTotal,setTestsTotal]=useState(0);
  const [testsPageSize,setTestsPageSize]=useState(10);
  const [results,setResults]=useState<Result[]>([]);
  const [resultsPage,setResultsPage]=useState(0);
  const [resultsTotal,setResultsTotal]=useState(0);
  const [resultsPageSize,setResultsPageSize]=useState(10);
  const [certificateEligibility,setCertificateEligibility]=useState<Record<number,CertificateEligibility>>({});
  const [issuingCertificateAttemptId,setIssuingCertificateAttemptId]=useState<number|null>(null);
  const [leaderboardTest,setLeaderboardTest]=useState<{assessment_id:number;title:string}|null>(null);
  const [leaderboardData,setLeaderboardData]=useState<LeaderboardData|null>(null);
  const [leaderboardLoading,setLeaderboardLoading]=useState(false);
  const [leaderboardError,setLeaderboardError]=useState('');
  const [tab,setTab]=useState<'tests'|'results'>('tests');
  const [attempt,setAttempt]=useState<Attempt|null>(null);
  const [responses,setResponses]=useState<Record<number,any>>({});
  const [incorrectPracticeProgress,setIncorrectPracticeProgress]=useState<Record<number,IncorrectPracticeProgress>>({});
  const [practiceResponses,setPracticeResponses]=useState<Record<number,any>>({});
  const [practiceFeedback,setPracticeFeedback]=useState<Record<number,boolean>>({});
  const [practiceSavingQuestionId,setPracticeSavingQuestionId]=useState<number|null>(null);
  const [practiceMode,setPracticeMode]=useState(false);
  const [practiceQuestionIndex,setPracticeQuestionIndex]=useState(0);
  const [practiceProgressLoading,setPracticeProgressLoading]=useState(false);
  const [practiceError,setPracticeError]=useState('');
  const practiceProgressRequestRef=useRef(0);
  const [index,setIndex]=useState(0);
  const [showQuestionNavigator,setShowQuestionNavigator]=useState(false);
  const [secondsLeft,setSecondsLeft]=useState<number|null>(null);
  const [loading,setLoading]=useState(true);
  const [busy,setBusy]=useState(false);
  const [saving,setSaving]=useState(false);
  const [error,setError]=useState('');
  const [notice,setNotice]=useState('');
  const [subjectFilter,setSubjectFilter]=useState('ALL');
  const [dirtyAnswers,setDirtyAnswers]=useState<Record<number,any>>({});
  const [showSubmit,setShowSubmit]=useState(false);
  const [pendingTestStart,setPendingTestStart]=useState<AssessmentCard|null>(null);
  const leaderboardRequestRef=useRef(0);
  const attemptRef=useRef<Attempt|null>(null);
  const dirtyRef=useRef<Record<number,any>>({});
  const saveQueueRef=useRef<Promise<void>>(Promise.resolve());
  const submitFnRef=useRef<(automatic?:boolean)=>Promise<void>>(async()=>{});
  const autoSubmitted=useRef(false);

  const loadOverview=useCallback(async()=>{
    setLoading(true);setError('');
    if(courseId===null){setTests([]);setResults([]);setTestsTotal(0);setResultsTotal(0);setCertificateEligibility({});setLoading(false);return;}
    try{
      const catalogParams=new URLSearchParams({language,limit:String(testsPageSize),offset:String(testsPage*testsPageSize)});
      if(subjectFilter!=='ALL')catalogParams.set('subjectCode',subjectFilter);
      catalogParams.set('courseId',String(courseId));
      const resultsParams=new URLSearchParams({language,limit:String(resultsPageSize),offset:String(resultsPage*resultsPageSize)});
      resultsParams.set('courseId',String(courseId));
      if(subjectFilter!=='ALL')resultsParams.set('subjectCode',subjectFilter);
      const [catalog,studentResults]=await Promise.all([
        api('/api/v1/learning/assessments?'+catalogParams.toString()),
        api('/api/v1/learning/assessment-results?'+resultsParams.toString())
      ]);
      const catalogItems=Array.isArray(catalog?.items)?catalog.items:(Array.isArray(catalog)?catalog:[]);
      const resultItems:Result[]=Array.isArray(studentResults?.items)?studentResults.items:(Array.isArray(studentResults)?studentResults:[]);
      setTests(catalogItems);
      setTestsTotal(Number(catalog?.total ?? catalogItems.length));
      setResults(resultItems);
      setResultsTotal(Number(studentResults?.total??(Array.isArray(studentResults)?studentResults.length:0)));
      const attemptIds=[...new Set(resultItems.flatMap(result=>{
        const history=Array.isArray(result.attempts)&&result.attempts.length?result.attempts:[result];
        return history.map(item=>Number(item.attempt_id)).filter(id=>Number.isSafeInteger(id)&&id>0);
      }))].slice(0,100);
      const eligibilityMap:Record<number,CertificateEligibility>={};
      if(attemptIds.length){
        try{
          const eligibility=await api('/api/v1/students/me/certificates/assessment-eligibility?courseId='+encodeURIComponent(String(courseId))+'&attemptIds='+attemptIds.join(','));
          for(const item of Array.isArray(eligibility?.items)?eligibility.items:[]){
            const id=Number(item.attempt_id);
            if(Number.isSafeInteger(id)&&id>0)eligibilityMap[id]=item as CertificateEligibility;
          }
        }catch{
          // Certificate status is supplemental to saved assessment results; keep results visible
          // when this optional endpoint is temporarily unavailable.
        }
      }
      setCertificateEligibility(eligibilityMap);
    }catch(e:any){if(e?.auth){router.replace('/login/student');return;}setError(e instanceof Error?e.message:'Could not load your tests and results.');}
    finally{setLoading(false);}
  },[router,language,resultsPage,resultsPageSize,subjectFilter,testsPage,testsPageSize,courseId]);

  const loadIncorrectPracticeProgress=useCallback(async(attemptId:number)=>{
    const requestId=++practiceProgressRequestRef.current;
    if(courseId===null){setIncorrectPracticeProgress({});setPracticeProgressLoading(false);return;}
    setPracticeProgressLoading(true);
    try {
      const result=await api('/api/v1/learning/assessment-attempts/'+attemptId+'/incorrect-practice?courseId='+encodeURIComponent(String(courseId)));
      if(requestId!==practiceProgressRequestRef.current)return;
      const next:Record<number,IncorrectPracticeProgress>={};
      for(const item of Array.isArray(result?.items)?result.items:[]){
        const id=Number(item.attempt_question_id);
        if(Number.isSafeInteger(id)&&id>0)next[id]=item as IncorrectPracticeProgress;
      }
      setIncorrectPracticeProgress(next);
      setPracticeError('');
    } finally {
      if(requestId===practiceProgressRequestRef.current)setPracticeProgressLoading(false);
    }
  },[courseId]);

  useEffect(()=>{setTestsPage(0);setResultsPage(0);},[courseId]);
  useEffect(()=>{
    if(subjectFilter==='ALL')return;
    if(!(activeCourse?.subjects||[]).some(subject=>String(subject.subject_code||subject.code||'')===subjectFilter))setSubjectFilter('ALL');
  },[courseId,activeCourse,subjectFilter]);

  async function changeCourse(value:string){
    await selectCourse(value);
    const params=new URLSearchParams(searchParams.toString());
    params.set('courseId',value);params.delete('subjectCode');
    router.replace('/student/tests?'+params.toString());
    setSubjectFilter('ALL');setTestsPage(0);setResultsPage(0);
  }
  function changeSubject(value:string){
    setSubjectFilter(value);setTestsPage(0);setResultsPage(0);
    const params=new URLSearchParams(searchParams.toString());
    if(courseId!==null)params.set('courseId',String(courseId));
    if(value==='ALL')params.delete('subjectCode');else params.set('subjectCode',value);
    router.replace('/student/tests?'+params.toString());
  }
  useEffect(()=>{void loadOverview();},[loadOverview]);
  useEffect(()=>{attemptRef.current=attempt;},[attempt]);

  const assessmentTypeLabel=(kind?:string)=>kind==='TOPIC_END'?translateUi(locale, 'legacy.web.topic.end.test.8a9ba225'):kind==='CHAPTER_END'?translateUi(locale, 'legacy.web.chapter.end.test.fede453c'):kind==='PREVIOUS_YEAR_PAPER'?t('Previous-year paper','पिछले वर्ष का प्रश्नपत्र'):translateUi(locale, 'legacy.web.admin.created.test.7c1bcdfd');
  const certificateEligibilityMessage=(reason?:string|null)=>{
    switch(reason){
      case 'ADMIN_CREATED_TEST_ONLY':return '';
      case 'RESULT_NOT_RELEASED':return translateUi(locale, 'legacy.web.certificate.unlocks.after.the.final.re.70095f6c');
      case 'SUBJECT_TRACK_NOT_ACTIVE':return translateUi(locale, 'legacy.web.an.active.enrollment.in.this.subject.a.36b70c5c');
      case 'PUBLISHED_LESSONS_NOT_AVAILABLE':return translateUi(locale, 'legacy.web.a.released.passing.admin.created.test..7df706dd');
      case 'SUBJECT_COMPLETION_REQUIRED':return translateUi(locale, 'legacy.web.test.certificates.do.not.require.compl.c6d71776');
      case 'PASS_THRESHOLD_NOT_MET':{
        const threshold=String(Object.values(certificateEligibility).find(item=>item.pass_threshold_percent)?.pass_threshold_percent||80);
        return t('The result is below the '+threshold+'% certificate threshold.','परिणाम प्रमाणपत्र की '+threshold+'% सीमा से कम है।');
      }
      case 'INVALID_SCORE':return translateUi(locale, 'legacy.web.this.result.has.no.valid.maximum.score.2ff9b3c6');
      case 'CERTIFICATE_REVOKED':return translateUi(locale, 'legacy.web.this.certificate.has.been.revoked.cont.334c43c0');
      default:return translateUi(locale, 'legacy.web.certificate.eligibility.is.unavailable.28d87202');
    }
  };

  async function issueCertificateForAttempt(attemptId:number){
    if(!Number.isSafeInteger(attemptId)||attemptId<1)return;
    setIssuingCertificateAttemptId(attemptId);setError('');setNotice('');
    try{
      const response=await apiFetch('/api/v1/students/me/certificates/issue',{
        method:'POST',headers:{'Content-Type':'application/json'},credentials:'same-origin',
        body:JSON.stringify({achievementType:'ASSESSMENT_PASS',assessmentAttemptId:attemptId,templateId:'CLASSIC',language:certificateLanguage,...(courseId!==null?{courseId}:{})})
      });
      const body=await response.json().catch(()=>({}));
      if(!response.ok)throw new Error(body.detail||body.message||body.error||'Certificate could not be issued.');
      setNotice(translateUi(locale, 'legacy.web.certificate.issued.successfully.view.o.48684d00'));
      await loadOverview();
      await refreshCertificateEligibilityForAttempts([attemptId]);
    }catch(e:any){
      setError(e?.message||'Certificate could not be issued.');
    }finally{
      setIssuingCertificateAttemptId(null);
    }
  }

  const filteredTests=tests.filter(t=>subjectFilter==='ALL'||t.subject_code===subjectFilter);
  const current=attempt?.questions?.[index];
  const currentResponse=current?responses[current.attemptQuestionId]??'':'';
  const currentQuestionSetId=current?(current.question_set_id||current.stimulus_id):null;
  const currentQuestionSetItems:QuestionSetItem[]=currentQuestionSetId&&attempt
    ?attempt.questions.flatMap((question,questionIndex)=>{
      const setId=question.question_set_id||question.stimulus_id;
      return setId===currentQuestionSetId&&question.stimulus
        ?[{question,number:questionIndex+1}]
        :[];
    }):[];
  const showingQuestionSet=currentQuestionSetItems.length>1;
  const released=attempt?.status==='RELEASED';
  const submitted=Boolean(attempt&&attempt.status!=='IN_PROGRESS');
  const answeredCount=attempt?.questions?.filter(q=>!q.isDeletedQuestion&&!isEmpty(responses[q.attemptQuestionId]??q.answer)).length||0;
  const isBpscTre=attempt?.scoring_policy_code==='BPSC_TRE_4_2026';
  const resultScore=Number(isBpscTre?(attempt?.merit_score??attempt?.final_score??attempt?.auto_score??0):(attempt?.final_score??attempt?.auto_score??0));
  const resultMax=Number(isBpscTre?(attempt?.merit_max_score??120):(attempt?.max_score??0));
  const resultPercent=resultMax>0?Math.round(resultScore/resultMax*100):0;
  const scoredQuestions=attempt?.questions?.filter(q=>!q.isDeletedQuestion&&(
    q.section_result_policy ? q.section_result_policy==='SCORED' :
    String(q.section_code||'').toUpperCase()!=='LANGUAGE_QUALIFYING'))||[];
  const correctCount=scoredQuestions.filter(q=>q.isCorrect===true).length;
  const incorrectCount=scoredQuestions.filter(q=>q.isCorrect===false).length;
  const unansweredCount=scoredQuestions.filter(q=>isEmpty(q.answer)).length;
  const notAttemptedCount=(attempt?.questions||[]).filter(q=>q.isNotAttempted===true).length;
  const topicPerformance=released?buildTopicMetrics(scoredQuestions):[];
  const microTopicPerformance=released?buildTopicMetrics(scoredQuestions,true):[];
  const incorrectQuestions=released?(attempt?.questions||[]).filter(q=>q.isCorrect===false):[];
  const masteredIncorrectCount=incorrectQuestions.filter(q=>incorrectPracticeProgress[Number(q.attemptQuestionId)]?.ever_correct===true).length;

  function isEmpty(value:any):boolean{
    if(value===null||value===undefined||value==='')return true;
    if(Array.isArray(value))return value.length===0;
    if(typeof value==='object')return Object.keys(value).length===0;
    return false;
  }
  function updateResponse(question:AttemptQuestion,value:any){
    if(question.isDeletedQuestion)return;
    setResponses(old=>({...old,[question.attemptQuestionId]:value}));
    const next={...dirtyRef.current,[question.attemptQuestionId]:value};
    dirtyRef.current=next;
    setDirtyAnswers(next);
    setNotice('');
  }


  async function submitIncorrectPracticeAnswer(question:AttemptQuestion){
    if(!attempt||attempt.status!=='RELEASED'||courseId===null)return;
    const questionId=Number(question.attemptQuestionId);
    const answer=practiceResponses[questionId];
    if(emptyPracticeResponse(answer)){
      setPracticeError(t('Enter an answer before checking it.','जाँचने से पहले उत्तर दें।'));
      return;
    }
    setPracticeSavingQuestionId(questionId);setPracticeError('');
    try{
      const result=await api('/api/v1/learning/assessment-attempts/'+attempt.attempt_id+'/incorrect-practice?courseId='+encodeURIComponent(String(courseId)),{
        method:'POST',body:JSON.stringify({attemptQuestionId:questionId,answer})
      });
      const isCorrect=Boolean(result?.last_correct);
      setPracticeFeedback(old=>({...old,[questionId]:isCorrect}));
      setIncorrectPracticeProgress(old=>({
        ...old,
        [questionId]:{
          ...(old[questionId]||{attempt_question_id:questionId,practiceable:true,practice_count:0}),
          practiceable:true,
          practice_count:Number(result?.practice_count??0),
          last_correct:isCorrect,
          ever_correct:Boolean(result?.ever_correct),
          last_practiced_at:result?.last_practiced_at??null
        }
      }));
    }catch(e:any){
      if(e?.auth){router.replace('/login/student');return;}
      setPracticeError(e instanceof Error?e.message:t('The retry could not be checked. Please try again.','दोबारा उत्तर की जाँच नहीं हो सकी। कृपया फिर प्रयास करें।'));
    }finally{setPracticeSavingQuestionId(null);}
  }

  const saveAnswersBatch=useCallback(async(entries:Array<[string|number,any]>)=>{
    const currentAttempt=attemptRef.current;
    if(!currentAttempt||currentAttempt.status!=='IN_PROGRESS'||entries.length===0)return;
    setSaving(true);
    const run=saveQueueRef.current.then(async()=>{
      const attemptCourseId=Number(currentAttempt.course_id);
      if(!Number.isSafeInteger(attemptCourseId)||attemptCourseId<=0)throw new Error('This test attempt has no verified course mapping. Answers remain saved locally until the course can be verified.');
      await api('/api/v1/learning/assessment-attempts/'+currentAttempt.attempt_id+'/answers?courseId='+encodeURIComponent(String(attemptCourseId)),{
        method:'PUT',
        body:JSON.stringify({answers:entries.map(([attemptQuestionId,answer])=>({attemptQuestionId:Number(attemptQuestionId),answer}))})
      });
    });
    saveQueueRef.current=run.catch(()=>{});
    try{await run;}finally{setSaving(false);}
  },[]);

  useEffect(()=>{
    if(!Object.keys(dirtyAnswers).length||!attempt||attempt.status!=='IN_PROGRESS')return;
    const snapshot=Object.entries(dirtyAnswers);
    const timer=window.setTimeout(async()=>{
      try{
        await saveAnswersBatch(snapshot);
        const remaining={...dirtyRef.current};
        for(const [key,value] of snapshot){
          const questionId=Number(key);
          if(Object.prototype.hasOwnProperty.call(remaining,questionId)&&JSON.stringify(remaining[questionId])===JSON.stringify(value))delete remaining[questionId];
        }
        dirtyRef.current=remaining;
        setDirtyAnswers(remaining);
      }catch{
        setNotice('Could not save the latest edit. It will be retried when you submit the test.');
      }
    },550);
    return()=>window.clearTimeout(timer);
  },[dirtyAnswers,attempt?.attempt_id,attempt?.status,saveAnswersBatch]);

  const refreshCertificateEligibilityForAttempts=useCallback(async(attemptIds:number[])=>{
    const ids=[...new Set(attemptIds.filter(id=>Number.isSafeInteger(id)&&id>0))].slice(0,100);
    if(!ids.length)return;
    try{
      const response=await api('/api/v1/students/me/certificates/assessment-eligibility?courseId='+encodeURIComponent(String(courseId))+'&attemptIds='+ids.join(','));
      const updates:Record<number,CertificateEligibility>={};
      for(const item of Array.isArray(response?.items)?response.items:[]){
        const id=Number(item.attempt_id);
        if(Number.isSafeInteger(id)&&id>0)updates[id]=item as CertificateEligibility;
      }
      setCertificateEligibility(current=>({...current,...updates}));
    }catch{
      // A temporary eligibility lookup failure must not hide the released test result.
    }
  },[]);

  function requestTestStart(test:AssessmentCard,hasInProgressAttempt:boolean){
    if(hasInProgressAttempt){
      void openTest(test.assessment_id);
      return;
    }
    setPendingTestStart(test);
  }

  function confirmTestStart(){
    const selected=pendingTestStart;
    if(!selected)return;
    setPendingTestStart(null);
    void openTest(selected.assessment_id);
  }

  async function openTest(testId:number){
    setBusy(true);setError('');setNotice('');setAttempt(null);setShowSubmit(false);autoSubmitted.current=false;
    try{
      if(courseId===null)throw new Error('Select an enrolled course before starting this test.');
      const data=await api('/api/v1/learning/assessments/'+testId+'/attempts?courseId='+encodeURIComponent(String(courseId))+'&language='+encodeURIComponent(language),{method:'POST'});
      const nextResponses:Record<number,any>={};
      (data.questions||[]).forEach((q:AttemptQuestion)=>{nextResponses[q.attemptQuestionId]=q.isDeletedQuestion?'':q.answer??'';});
      setAttempt(data);attemptRef.current=data;setResponses(nextResponses);dirtyRef.current={};setDirtyAnswers({});setIndex(0);setTab('tests');
      if(data.status==='IN_PROGRESS')setNotice('Your attempt is saved. Answers save automatically; you can return and resume until the deadline.');
    }catch(e:any){if(e?.auth){router.replace('/login/student');return;}setError(e instanceof Error?e.message:'Could not start this test.');}
    finally{setBusy(false);}
  }

  async function openResult(attemptId:number){
    setBusy(true);setError('');setNotice('');
    try{
      if(courseId===null)throw new Error('Select the course that contains this test result.');
      const data=await api('/api/v1/learning/assessment-attempts/'+attemptId+'?courseId='+encodeURIComponent(String(courseId)));
      const nextResponses:Record<number,any>={};
      (data.questions||[]).forEach((q:AttemptQuestion)=>{nextResponses[q.attemptQuestionId]=q.isDeletedQuestion?'':q.answer??'';});
      setAttempt(data);attemptRef.current=data;setResponses(nextResponses);dirtyRef.current={};setDirtyAnswers({});setIndex(0);setTab('results');
      setPracticeResponses({});setPracticeFeedback({});setPracticeMode(false);setPracticeQuestionIndex(0);setPracticeError('');setIncorrectPracticeProgress({});
      if(data.status==='RELEASED'){
        try{await loadIncorrectPracticeProgress(attemptId);}catch{setPracticeError(t('Practice history could not be loaded. Refresh this result to try again.','अभ्यास इतिहास लोड नहीं हो सका। दोबारा प्रयास करने के लिए परिणाम रीफ़्रेश करें।'));}
        await refreshCertificateEligibilityForAttempts([attemptId]);
      }
    }catch(e:any){if(e?.auth){router.replace('/login/student');return;}setError(e instanceof Error?e.message:'Could not open this result.');}
    finally{setBusy(false);}
  }

  async function openLeaderboard(test:{assessment_id:number;title:string}){
    const requestId=++leaderboardRequestRef.current;
    setLeaderboardTest(test);setLeaderboardData(null);setLeaderboardError('');setLeaderboardLoading(true);
    try{
      if(courseId===null)throw new Error('Select an enrolled course before viewing this leaderboard.');
      const data=await api('/api/v1/learning/assessments/'+test.assessment_id+'/leaderboard?courseId='+encodeURIComponent(String(courseId))+'&language='+encodeURIComponent(language));
      if(leaderboardRequestRef.current===requestId)setLeaderboardData(data as LeaderboardData);
    }catch(e:any){
      if(leaderboardRequestRef.current!==requestId)return;
      if(e?.auth){setLeaderboardTest(null);router.replace('/login/student');return;}
      setLeaderboardError(e instanceof Error?e.message:'Could not load this test leaderboard.');
    }finally{if(leaderboardRequestRef.current===requestId)setLeaderboardLoading(false);}
  }

  function closeLeaderboard(){
    leaderboardRequestRef.current++;
    setLeaderboardTest(null);setLeaderboardData(null);setLeaderboardError('');setLeaderboardLoading(false);
  }

  useEffect(()=>{
    if(!leaderboardTest)return;
    const previousOverflow=document.body.style.overflow;
    document.body.style.overflow='hidden';
    const onKeyDown=(event:KeyboardEvent)=>{
      if(event.key==='Escape'){
        leaderboardRequestRef.current++;
        setLeaderboardTest(null);setLeaderboardData(null);setLeaderboardError('');setLeaderboardLoading(false);
      }
    };
    window.addEventListener('keydown',onKeyDown);
    return ()=>{
      window.removeEventListener('keydown',onKeyDown);
      document.body.style.overflow=previousOverflow;
    };
  },[leaderboardTest]);

  function formatMarks(value:number|string){
    const number=Number(value);
    return Number.isFinite(number)?number.toLocaleString(undefined,{maximumFractionDigits:2}):String(value);
  }

  function studentInitials(name:string){
    return name.trim().split(/\s+/).filter(Boolean).slice(0,2).map(part=>part.charAt(0)).join('').toUpperCase()||'S';
  }

  const flushSavedAnswers=useCallback(async()=>{
    const currentAttempt=attemptRef.current;
    if(!currentAttempt||currentAttempt.status!=='IN_PROGRESS')return;
    const entries=Object.entries(dirtyRef.current);
    if(entries.length)await saveAnswersBatch(entries);
    dirtyRef.current={};setDirtyAnswers({});
  },[saveAnswersBatch]);

  const submitTest=useCallback(async(automatic=false)=>{
    const currentAttempt=attemptRef.current;
    if(!currentAttempt||currentAttempt.status!=='IN_PROGRESS'||autoSubmitted.current)return;
    autoSubmitted.current=true;setBusy(true);setError('');setNotice('');
    try{
      let pendingAnswersWereNotSaved=false;
      try{await flushSavedAnswers();}
      catch(e){
        if(!automatic)throw e;
        // The server deadline must still finalize the attempt. Keep the failure
        // visible after the submit response: the result contains only answers
        // durably saved before the deadline, never the unsaved local draft.
        pendingAnswersWereNotSaved=true;
      }
      const attemptCourseId=Number(currentAttempt.course_id);
      if(!Number.isSafeInteger(attemptCourseId)||attemptCourseId<=0)throw new Error('This test attempt has no verified course mapping. It was not submitted to another course.');
      const data=await api('/api/v1/learning/assessment-attempts/'+currentAttempt.attempt_id+'/submit?courseId='+encodeURIComponent(String(attemptCourseId)),{method:'POST'});
      setAttempt(data);attemptRef.current=data;setShowSubmit(false);
      setTab(data.status==='RELEASED'?'results':'tests');
      const submissionNotice=data.status==='RELEASED'?'Your test was submitted and the result has been saved.': 'Your test was submitted. Fill-in, short-answer and long-answer responses are waiting for an assigned staff reviewer. Your final score and feedback will appear after all required answers are checked.';
      setNotice(pendingAnswersWereNotSaved
        ?'Time expired. One or more latest answers could not be saved and are not included in this result. '+submissionNotice
        :submissionNotice);
      await loadOverview();
      if(data.status==='RELEASED'){
        try{await loadIncorrectPracticeProgress(Number(data.attempt_id||currentAttempt.attempt_id));}catch{/* Official results remain visible if practice progress is temporarily unavailable. */}
        await refreshCertificateEligibilityForAttempts([Number(data.attempt_id||currentAttempt.attempt_id)]);
      }
    }catch(e:any){
      autoSubmitted.current=false;
      setError(e instanceof Error?e.message:'Could not submit your test. Saved answers are still preserved.');
    }finally{setBusy(false);}
  },[loadOverview,flushSavedAnswers,refreshCertificateEligibilityForAttempts,loadIncorrectPracticeProgress]);
  useEffect(()=>{submitFnRef.current=submitTest;},[submitTest]);

  useEffect(()=>{
    if(!attempt||attempt.status!=='IN_PROGRESS'||!attempt.deadline_at){setSecondsLeft(null);return;}
    const update=()=>{
      const remaining=Math.max(0,Math.ceil((new Date(attempt.deadline_at).getTime()-Date.now())/1000));
      setSecondsLeft(remaining);
      if(remaining===0&&!autoSubmitted.current)void submitFnRef.current(true);
    };
    update();const timer=window.setInterval(update,1000);
    return()=>window.clearInterval(timer);
  },[attempt?.attempt_id,attempt?.deadline_at,attempt?.status]);

  async function closeAttempt(){
    if(attempt?.status==='IN_PROGRESS'){
      setBusy(true);setError('');setNotice('');
      try{
        await flushSavedAnswers();
      }catch(e:any){
        setError(e instanceof Error?e.message:t('Your latest answers could not be saved. Please stay on this test and retry before leaving.','आपके नवीनतम उत्तर सहेजे नहीं जा सके। कृपया इस टेस्ट पर बने रहें और बाहर जाने से पहले दोबारा प्रयास करें।'));
        setNotice(t('Your test has not been closed. Retry the save, then leave safely.','आपका टेस्ट बंद नहीं किया गया है। सुरक्षित रूप से बाहर जाने से पहले सेव दोबारा करें।'));
        setBusy(false);
        return;
      }
      setBusy(false);
    }
    practiceProgressRequestRef.current++;
    attemptRef.current=null;
    setAttempt(null);setResponses({});setIncorrectPracticeProgress({});setPracticeResponses({});setPracticeFeedback({});setPracticeMode(false);setPracticeQuestionIndex(0);setPracticeProgressLoading(false);setPracticeError('');dirtyRef.current={};setDirtyAnswers({});setIndex(0);setShowSubmit(false);setError('');setNotice('');autoSubmitted.current=false;
    void loadOverview();
  }

  const noEnrolledCourses = !loadingCourses && courses.length === 0 && !attempt &&
    (!courseError || courseError === 'This course is not enrolled in your current institution account.');
  if (noEnrolledCourses) return <main className={styles.shell}>
    <StudentEmptyState icon="tests" title={<UiText message="student.empty.tests.title" />}
      message={<UiText message="student.empty.tests.message" />}
      primaryActionHref="/student/marketplace" primaryActionLabel={<UiText message="student.empty.dashboard.action" />}
      secondaryActionHref="/student" secondaryActionLabel={<UiText message="web.navigation.student.today" />} />
  </main>;

  return <main className={styles.shell}>
    <section className={styles.wrap}>
      {courseError&&<div className={styles.error} role="alert">{courseError}</div>}{!attempt?<>
        {error&&<div className={styles.error} role="alert">{error}</div>}
        <div className={styles.tabs}><button type="button" className={tab==='tests'?styles.activeTab:''} onClick={()=>setTab('tests')}>{translateUi(locale, 'legacy.web.available.tests.83298a6c')} <span>{testsTotal}</span></button><button type="button" className={tab==='results'?styles.activeTab:''} onClick={()=>setTab('results')}>{translateUi(locale, 'legacy.web.my.results.f7fbefd3')} <span>{resultsTotal}</span></button></div>
        <InstitutionCourseSubjectScope courses={courses} activeCourse={activeCourse} courseId={courseId}
          onCourseChange={value=>void changeCourse(value)} subjectCode={subjectFilter} onSubjectChange={changeSubject}
          loading={loadingCourses} language={locale} courseLabel={t('Course','कोर्स')} subjectLabel={t('Subject','विषय')}
          allSubjectsLabel={t('All subjects','सभी विषय')} showSubject={!assessmentOnlyCourse} />
        {tab==='tests'?<>
          <div className={styles.toolbar}><div><span className={styles.eyebrow}>{translateUi(locale, 'legacy.web.your.assessments.c34efa9f')}</span><h2>{translateUi(locale, 'legacy.web.tests.available.to.you.6ba5d74e')}</h2><p>{courseId!==null?translateUi(locale, 'legacy.web.tests.are.shown.for.the.selected.cours.48e44b0e'):translateUi(locale, 'legacy.web.tests.are.shown.only.for.your.enrolled.57cf4f75')}</p></div></div>
          {loading?<div className={styles.empty}>{translateUi(locale, 'legacy.web.loading.your.tests.ff94a584')}</div>:error?null:filteredTests.length===0?<StudentEmptyState icon="tests" title={translateUi(locale, 'legacy.web.no.published.tests.yet.04ce394c')} message={translateUi(locale, 'legacy.web.your.teacher.s.published.tests.will.ap.450888e9')} primaryActionHref="/student/learn" primaryActionLabel={<UiText message="web.navigation.student.learnTopics" />} onRetry={() => void loadOverview()} retryLabel={translateUi(locale, 'legacy.web.refresh.944128d0')} retryDisabled={loading}/>:<div className={styles.testGrid}>{filteredTests.map(test=>{
            const started=Boolean(test.in_progress_attempt_id);
            const used=Number(test.attempts_used||0);
            const resultAvailable=Boolean(test.latest_result_attempt_id);
            const exhausted=!started&&used>=Number(test.max_attempts);
            return <article className={styles.testCard} key={test.assessment_id}><div className={styles.cardTop}><span className={styles.testSymbol}>✓</span>{assessmentOnlyCourse?<span className={styles.subjectChip}>{t('Exam series','परीक्षा श्रृंखला')}</span>:test.subject_code==='maths'?<span className={styles.subjectChip}>{translateUi(locale, 'legacy.web.mathematics.4cf6be1a')}</span>:test.subject_code==='science'?<span className={styles.subjectChip}>{translateUi(locale, 'legacy.web.science.f85a10aa')}</span>:test.subject_name?.trim()?<span className={styles.subjectChip}>{test.subject_name}</span>:null}<span className={styles.subjectChip}>{assessmentTypeLabel(test.assessment_type)}</span>{test.chapter_name?.trim()&&<span className={styles.subjectChip}><LocaleText hinglish="अध्याय: " english="Chapter: " />{test.chapter_name}</span>}</div><h3>{test.title}</h3>{test.test_id&&<small>{translateUi(locale, 'legacy.web.test.id.f22e0b35')}: {test.test_id}</small>}<p>{test.description||test.chapter_name||(assessmentOnlyCourse?t('Previous-year exam paper','पिछले वर्ष का प्रश्नपत्र'):test.subject_name||'')}</p><div className={styles.cardMeta}><span>▤ {test.question_count} {translateUi(locale, 'legacy.web.questions.fa34dc08')}</span><span>◷ {test.duration_minutes} {translateUi(locale, 'legacy.web.min.72242533')}</span><span>★ {test.max_score} {translateUi(locale, 'legacy.web.marks.57368a8d')}</span></div><div className={styles.attemptTrack}><span>{translateUi(locale, 'legacy.web.attempts.used.1eef4b49')}</span><b>{used} / {test.max_attempts}</b></div><div className={styles.attemptBar}><i style={{width:Math.min(100,used/Math.max(1,test.max_attempts)*100)+'%'}}/></div><div className={styles.cardActions}><button type="button" className={styles.primaryButton} disabled={busy||exhausted} onClick={()=>requestTestStart(test,started)}>{busy?translateUi(locale, 'legacy.web.opening.c30c8984'):started?translateUi(locale, 'legacy.web.resume.test.f20ec881'):exhausted?translateUi(locale, 'legacy.web.attempts.used.6cc262d7'):translateUi(locale, 'legacy.web.start.test.84f53ec2')}</button>{!started&&<button type="button" className={styles.leaderboardButton} disabled={leaderboardLoading} onClick={()=>void openLeaderboard(test)}><span aria-hidden="true">♛</span> {translateUi(locale, 'legacy.web.top.20.leaderboard.9f98bf6d')}</button>}{!started&&resultAvailable&&<button type="button" className={styles.resultLink} disabled={busy} onClick={()=>void openResult(Number(test.latest_result_attempt_id))}>{translateUi(locale, 'legacy.web.latest.result.e927be6a')}</button>}</div>{exhausted&&!resultAvailable&&<small className={styles.muted}>{translateUi(locale, 'legacy.web.you.have.used.all.allowed.attempts.afaa7d9e')}</small>}</article>;
          })}</div>}
          <PremiumPagination page={testsPage} total={testsTotal} pageSize={testsPageSize}
            onPageChange={setTestsPage} onPageSizeChange={size=>{setTestsPageSize(size);setTestsPage(0);}}
            itemLabel={translateUi(locale, 'legacy.web.available.tests.0852a38c')} loading={loading} />
        </>:<>
          <div className={styles.toolbar}><div><span className={styles.eyebrow}>{translateUi(locale, 'legacy.web.saved.results.804cf2f3')}</span><h2>{translateUi(locale, 'legacy.web.your.test.history.6548bc4c')}</h2><p>{translateUi(locale, 'legacy.web.only.released.results.appear.here.pend.8cf88a8d')}</p></div><button className={styles.secondaryButton} type="button" onClick={()=>void loadOverview()}>{translateUi(locale, 'legacy.web.refresh.944128d0')}</button></div>
          {loading?<div className={styles.empty}>{translateUi(locale, 'legacy.web.loading.saved.results.0ba7f16c')}</div>:error?null:results.length===0?<StudentEmptyState icon="tests" title={translateUi(locale, 'legacy.web.no.released.results.yet.c64adf39')} message={translateUi(locale, 'legacy.web.when.you.finish.a.test.your.score.and..9b05ae07')} onRetry={() => void loadOverview()} retryLabel={translateUi(locale, 'legacy.web.refresh.944128d0')} retryDisabled={loading}/>:<div className={styles.resultList}>{results.map(result=>{
             const latestAttempts=Array.isArray(result.attempts)&&result.attempts.length?result.attempts.slice(0,3):[{attempt_id:result.attempt_id,attempt_number:result.attempt_number,status:result.status,submitted_at:result.submitted_at,released_at:result.released_at,final_score:result.final_score,max_score:result.max_score}];
             const bestScore=Number(result.best_score??Math.max(...latestAttempts.map(item=>Number(item.final_score??0))));
             const resultMax=Number(result.max_score)||0;
             const bestPercent=resultMax>0?Math.round(bestScore/resultMax*100):0;
             const attemptsInHistory=Number(result.attempt_count??latestAttempts.length);
             return <article key={result.assessment_id} className={styles.resultCard}>
               <span className={styles.resultIcon}>✓</span>
               <div className={styles.resultSummary}>
                 <h3>{result.assessment_title}</h3>{result.test_id&&<small>{translateUi(locale, 'legacy.web.test.id.f22e0b35')}: {result.test_id}</small>}
                 <p>{assessmentTypeLabel(result.assessment_type)}{(result.subject_name||(assessmentOnlyCourse?activeCourse?.display_name:''))?' · '+(result.subject_name||(assessmentOnlyCourse?activeCourse?.display_name:'')):''}{result.chapter_name?' · '+result.chapter_name:''}</p>
                 <small>{attemptsInHistory} {translateUi(locale, attemptsInHistory === 1 ? 'legacy.web.released.attempt.a2ac0123' : 'web.count.releasedAttemptsPlural')} · {result.question_count} {translateUi(locale, 'legacy.web.questions.fa34dc08')} · {translateUi(locale, 'legacy.web.latest.397aaf9b')} {fmtDate(result.released_at)}</small>
               </div>
               <div className={styles.score} aria-label={'Best score among latest attempts: '+bestScore+' out of '+resultMax}>
                 <b>{bestScore} <small>/ {resultMax}</small></b><span>{bestPercent}%</span><small>Best of last {Math.min(3,latestAttempts.length)}</small>
               </div>
               <div className={styles.resultAttemptPicker}>
                 <span>{translateUi(locale, 'legacy.web.open.attempt.feedback.b3629ab0')} <small>· {translateUi(locale, 'legacy.web.newest.first.8fc54e8c')}</small></span>
                 <div>{latestAttempts.map((item,attemptIndex)=>{
                   const positionLabel=attemptIndex===0?'Latest':attemptIndex===1?'Previous':'Earlier';
                   const scoreLabel=Number(item.final_score??0)+' / '+Number(item.max_score??resultMax);
                   const attemptId=Number(item.attempt_id);
                   const certificate=certificateEligibility[attemptId];
                   const certificateId=Number(certificate?.certificate_id||0);
                   return <div key={item.attempt_id} className={styles.resultAttemptItem}>
                     <button type="button" className={styles.resultAttemptButton} disabled={busy} onClick={()=>void openResult(attemptId)} aria-label={t('Open '+positionLabel.toLowerCase()+' attempt #'+item.attempt_number+', score '+scoreLabel,'प्रयास #'+item.attempt_number+' खोलें, अंक '+scoreLabel)} title={positionLabel+' · '+translateUi(locale, 'legacy.web.attempt.b10a594c')+' #'+item.attempt_number+' · '+scoreLabel}>
                       <b>{attemptIndex+1}</b><span>{positionLabel}</span>
                     </button>
                     {certificate?.certificate_status==='ISSUED'&&certificateId>0?(
                       <div className={styles.certificateActionLinks}>
                         <Link href={'/student/certificates?courseId='+encodeURIComponent(String(courseId || ''))+'&certificateId='+certificateId}>{translateUi(locale, 'legacy.web.view.certificate.07663aac')}</Link>
                         
                         
                         <a href={'/certificate/verify?code='+encodeURIComponent(certificate?.certificate_number||'')} target="_blank" rel="noreferrer">{translateUi(locale, 'legacy.web.verify.status.8146b8bf')}</a>
                       </div>
                     ):certificate?.certificate_status==='REVOKED'?(
                       <div className={styles.certificateActionLinks}>
                         <small className={styles.certificateEligibilityHint}>{translateUi(locale, 'legacy.web.certificate.revoked.29f7fafd')}</small>
                         <a href={'/certificate/verify?code='+encodeURIComponent(certificate?.certificate_number||'')} target="_blank" rel="noreferrer">{translateUi(locale, 'legacy.web.verify.status.8146b8bf')}</a>
                       </div>
                     ):certificate?.eligible?(
                       <button type="button" className={styles.certificateIssueButton}
                         disabled={issuingCertificateAttemptId!==null}
                         onClick={()=>void issueCertificateForAttempt(attemptId)}>
                         {issuingCertificateAttemptId===attemptId?translateUi(locale, 'legacy.web.issuing.1efee91b'):translateUi(locale, 'legacy.web.issue.certificate.2e69c02c')}
                       </button>
                     ):(
                       <small className={styles.certificateEligibilityHint}>{certificateEligibilityMessage(certificate?.eligibility_reason)}</small>
                     )}
                   </div>;
                 })}
                   <button type="button" className={styles.leaderboardButton} disabled={leaderboardLoading}
                     onClick={()=>void openLeaderboard({assessment_id:result.assessment_id,title:result.assessment_title})}>
                     <span aria-hidden="true">♛</span> {translateUi(locale, 'legacy.web.leaderboard.5be07c6e')}
                   </button>
                 </div>
               </div>
             </article>;
           })}</div>}
          <PremiumPagination page={resultsPage} total={resultsTotal} pageSize={resultsPageSize}
            onPageChange={setResultsPage} onPageSizeChange={size=>{setResultsPageSize(size);setResultsPage(0);}}
            itemLabel={translateUi(locale, 'legacy.web.released.results.cd3a88a6')} loading={loading} />
        </>}
      </>:<>
        <div className={styles.attemptHeader}><button className={styles.backButton} type="button" disabled={busy} onClick={()=>void closeAttempt()}>← {translateUi(locale, 'legacy.web.tests.results.f949f4ee')}</button><span className={styles.attemptState}>{attempt.status.replaceAll('_',' ')}</span></div>
        <div className={styles.attemptTitle}><div><span className={styles.eyebrow}>{attempt.subject_name}{attempt.chapter_name?' · '+attempt.chapter_name:''}</span><h1>{attempt.assessment_title}</h1>{attempt.test_id&&<small>{translateUi(locale, 'legacy.web.test.id.f22e0b35')}: {attempt.test_id}</small>}<p>{translateUi(locale, 'legacy.web.attempt.b10a594c')} {attempt.attempt_number} · {attempt.questions.length} {translateUi(locale, 'legacy.web.questions.fa34dc08')} · {attempt.max_score} {translateUi(locale, 'legacy.web.marks.57368a8d')}</p></div>{attempt.status==='IN_PROGRESS'&&<div className={styles.timerBox}><small>{translateUi(locale, 'legacy.web.time.remaining.6d99bc57')}</small><b className={secondsLeft!==null&&secondsLeft<300?styles.timeWarning:''}>{secondsLeft===null?'--:--':clock(secondsLeft)}</b><span>{saving?translateUi(locale, 'legacy.web.saving.answer.3950845d'):translateUi(locale, 'legacy.web.answers.auto.save.0f25a7cb')}</span></div>}</div>
        {error&&<div className={styles.error} role="alert">{error}</div>}{notice&&<div className={styles.notice} role="status">{notice}</div>}
        {attempt.translation_complete===false&&<div className={styles.languageNotice} role="status">
          <b><UiText message="legacy.web.language.coverage.047432da" /></b>
          <span><UiText message="legacy.web.some.test.questions.do.not.yet.have.a..4b8d7d84" /></span>
        </div>}
        {released?<section className={styles.releasedResult} aria-live="polite">
          <div className={styles.resultHero}>
            <span className={styles.resultHeroIcon}>✓</span>
            <div><span className={styles.eyebrow}>{translateUi(locale, 'legacy.web.result.ready.a835d9c8')}</span><h2>{translateUi(locale, 'legacy.web.test.submitted.successfully.70e5c363')}</h2><p>{translateUi(locale, 'legacy.web.your.test.is.closed.review.one.questio.abbd2276')}</p></div>
          </div>
          <div className={styles.resultScoreGrid}>
            <article className={styles.resultScorePrimary}>
              <small>{isBpscTre?t('Merit score','मेरिट स्कोर'):translateUi(locale, 'legacy.web.your.score.67516f44')}</small>
              <strong>{resultScore} <span>/ {resultMax}</span></strong>
              <div className={styles.resultScoreProgress}><i style={{width:Math.min(100,Math.max(0,resultPercent))+'%'}}/></div>
              <b>{resultPercent}%</b><p>{isBpscTre?t('Merit percentage · Language is shown separately','मेरिट प्रतिशत · भाषा का अंक अलग दिखाया गया है'):translateUi(locale, 'legacy.web.overall.score.bddc06dc')}</p>
            </article>
            <article className={styles.resultMetric}><strong>{correctCount}</strong><span>{t(translateUi(locale, 'legacy.web.correct.d01db0a2'),'सही')}</span></article>
            <article className={styles.resultMetric}><strong>{incorrectCount}</strong><span>{translateUi(locale, 'legacy.web.incorrect.c7d63751')}</span></article>
            <article className={styles.resultMetric}><strong>{unansweredCount}</strong><span>{translateUi(locale, 'legacy.web.not.answered.f674e469')}</span></article>
            {attempt.scoring_policy_code==='BPSC_TRE_4_2026'&&<article className={styles.resultMetric}>
              <strong>{notAttemptedCount}</strong><span>{t('E selected · no penalty','E चुना · कोई कटौती नहीं')}</span>
            </article>}
          </div>
          {released&&Array.isArray(attempt.section_results)&&attempt.section_results.length>0&&<section className={styles.resultDetails}>
            <div className={styles.resultDetailsHeading}>
              <h3>{t('Section-wise scored results','खंडवार स्कोर परिणाम')}</h3>
              <p>{t('General Studies and Computer Science are scored separately. Their marks add up to the overall result.','सामान्य अध्ययन और कंप्यूटर विज्ञान के अंक अलग-अलग दिखाए जाते हैं। दोनों का योग कुल परिणाम है।')}</p>
            </div>
            <div className={styles.resultScoreGrid}>
              {attempt.section_results.map(section=>{
                const net=Number(section.net_score??0);
                const max=Number(section.max_score??0);
                const percent=max>0?Math.round(net/max*100):0;
                return <article className={styles.resultMetric} key={section.section_code}>
                  <strong>{net.toLocaleString(undefined,{maximumFractionDigits:2})}<small> / {max.toLocaleString(undefined,{maximumFractionDigits:2})}</small></strong>
                  <span>{section.section_name||(
                    section.section_code==='GENERAL_STUDIES'?t('General Studies','सामान्य अध्ययन'):
                    section.section_code==='COMPUTER_SCIENCE'?t('Computer Science','कंप्यूटर विज्ञान'):section.section_code
                  )}</span>
                  <small>{percent}% · {section.correct_count} {t('correct','सही')} · {section.incorrect_count} {t('incorrect','गलत')} · {section.unanswered_count} {t('unanswered','अनुत्तरित')}</small>
                  {Number(section.penalty_marks)>0&&<small>{t('Penalty','नकारात्मक अंक')}: −{Number(section.penalty_marks).toLocaleString(undefined,{maximumFractionDigits:2})}</small>}
                </article>;
              })}
            </div>
            {Number(attempt.penalty_score)>0&&<p>{t('Total merit-section negative marking','कुल मेरिट अनुभाग की नकारात्मक कटौती')}: −{Number(attempt.penalty_score).toLocaleString(undefined,{maximumFractionDigits:2})}
              {attempt.scoring_policy_code==='BPSC_TRE_4_2026'
                ?t(' (one-third for each wrong or blank scored question; E has no penalty)',' (हर गलत या खाली स्कोर वाले प्रश्न पर एक-तिहाई; E पर कोई कटौती नहीं)')
                :t(' (configured fraction of marks for each wrong scored answer)',' (हर गलत स्कोर वाले उत्तर पर निर्धारित अंश)')}.</p>}
          </section>}
          {released&&Array.isArray(attempt.qualifying_sections)&&attempt.qualifying_sections.length>0&&<section className={styles.resultDetails}>
            <div className={styles.resultDetailsHeading}>
              <h3>{t('Qualifying language section','अर्हकारी भाषा अनुभाग')}</h3>
              <p>{t('Shown separately; these questions are not added to the General Studies + Computer Science score.','इसे अलग दिखाया गया है; इन प्रश्नों के अंक सामान्य अध्ययन + कंप्यूटर विज्ञान के कुल स्कोर में नहीं जोड़े जाते।')}</p>
              {attempt.scoring_policy_code==='BPSC_TRE_4_2026'&&<p>
                {t('Minimum required:','न्यूनतम आवश्यक अंक:')} {Number(attempt.language_minimum_score??9).toLocaleString(undefined,{maximumFractionDigits:2})} / {Number(attempt.language_qualifying_max_score??30).toLocaleString(undefined,{maximumFractionDigits:2})}
                {' · '}<strong>{attempt.language_qualifies?t('Qualified','अर्ह'):t('Not qualified','अर्ह नहीं')}</strong>
              </p>}
            </div>
            <div className={styles.resultScoreGrid}>
              {attempt.qualifying_sections.map(section=><article className={styles.resultMetric} key={section.section_code}>
                <strong>{attempt.scoring_policy_code==='BPSC_TRE_4_2026'
                    ?Number(section.net_score??0).toLocaleString(undefined,{maximumFractionDigits:2})+' / '+Number(section.max_score??0).toLocaleString(undefined,{maximumFractionDigits:2})
                    :section.correct_count+' / '+section.question_count}</strong>
                <span>{section.section_name||section.section_code}</span>
                <small>{section.incorrect_count} {t('incorrect','गलत')} · {section.unanswered_count} {t('blank','खाली')} · {Number(section.not_attempted_count??0)} {t('E selected','E चुना')}</small>
              </article>)}
            </div>
          </section>}
          {released&&attempt.scoring_policy_code==='BPSC_TRE_4_2026'&&Array.isArray(attempt.category_minimums)&&attempt.category_minimums.length>0&&<section className={styles.resultDetails}>
            <div className={styles.resultDetailsHeading}>
              <h3>{t('BPSC category minimum qualifying scores','BPSC श्रेणीवार न्यूनतम अर्हता अंक')}</h3>
              <p>{t('Part I Language is qualifying only. These category thresholds apply to the 120-mark merit score from General Studies + Computer Science.','भाग-I भाषा केवल अर्हकारी है। ये श्रेणीवार सीमाएँ सामान्य अध्ययन + कंप्यूटर विज्ञान के 120 अंकों के मेरिट स्कोर पर लागू होती हैं।')}</p>
            </div>
            <div className={styles.resultScoreGrid}>
              {attempt.category_minimums.map(item=><article className={styles.resultMetric} key={item.category_code}>
                <strong>{Number(item.minimum_percent).toLocaleString(undefined,{maximumFractionDigits:1})}%</strong>
                <span>{item.label}</span>
                <small>{t('Minimum','न्यूनतम')}: {Number(item.minimum_marks).toLocaleString(undefined,{maximumFractionDigits:2})} / {Number(item.denominator_marks).toLocaleString(undefined,{maximumFractionDigits:0})} {t('merit marks','मेरिट अंक')}</small>
              </article>)}
            </div>
            {attempt.category_minimums_basis_note&&<small>{attempt.category_minimums_basis_note}</small>}
            {attempt.category_minimums.some(item=>item.domicile_note)&&<small>{t('The 32% women/Divyang concession is conditional on Bihar domicile. Do not treat this as your personal cutoff until your category and domicile are confirmed.','महिला/दिव्यांग अभ्यर्थियों के लिए 32% की छूट बिहार के मूल निवासी होने पर निर्भर है। श्रेणी और निवास की पुष्टि से पहले इसे अपना व्यक्तिगत कटऑफ न मानें।')}</small>}
          </section>}
          {released&&Array.isArray(attempt.practice_only_sections)&&attempt.practice_only_sections.length>0&&<section className={styles.resultDetails}>
            <div className={styles.resultDetailsHeading}>
              <h3>{t('Practice-only sections','केवल अभ्यास अनुभाग')}</h3>
              <p>{t('These questions are tracked separately and do not affect the scored total.','इन प्रश्नों को अलग से ट्रैक किया जाता है और ये कुल स्कोर को प्रभावित नहीं करते।')}</p>
            </div>
            <div className={styles.resultScoreGrid}>
              {attempt.practice_only_sections.map(section=><article className={styles.resultMetric} key={section.section_code}>
                <strong>{section.correct_count} / {section.question_count}</strong>
                <span>{section.section_name||section.section_code}</span>
              </article>)}
            </div>
          </section>}

          {released&&<section className={styles.topicAnalyticsSection} aria-labelledby="qe-topic-analysis-title">
            <div className={styles.resultDetailsHeading}>
              <h3 id="qe-topic-analysis-title">{t('Topic-wise analysis','विषय-वार विश्लेषण')}</h3>
              <p>{t('See which topics you answered correctly, where you lost marks, and which topics deserve more revision. Blank answers stay separate from incorrect answers; answers without a binary correctness grade are shown separately.','देखें कि किन विषयों में सही उत्तर मिले, कहाँ अंक कटे और किन विषयों को दोहराने की ज़रूरत है। खाली उत्तरों को गलत उत्तरों से अलग रखा गया है।')}</p>
            </div>
            {topicPerformance.length===0
              ?<p className={styles.topicAnalyticsEmpty}>{t('Topic tags are not available for the scored questions in this result.','इस परिणाम के स्कोर वाले प्रश्नों के लिए विषय टैग उपलब्ध नहीं हैं।')}</p>
              :<div className={styles.topicAnalyticsTableWrap}><table className={styles.topicAnalyticsTable}>
                <thead><tr>
                  <th scope="col">{t('Topic','विषय')}</th><th scope="col">{t('Questions','प्रश्न')}</th>
                  <th scope="col">{t('Correct','सही')}</th><th scope="col">{t('Incorrect','गलत')}</th>
                  <th scope="col">{t('Unanswered','अनुत्तरित')}</th><th scope="col">{t('Not Attempted (E)','E से छोड़े')}</th><th scope="col">{t('Not classified','वर्गीकृत नहीं')}</th><th scope="col">{t('Accuracy','सटीकता')}</th>
                  <th scope="col">{t('Net marks','शुद्ध अंक')}</th>
                </tr></thead>
                <tbody>{topicPerformance.map(metric=><tr key={metric.topic}>
                  <th scope="row">{metric.topic}</th><td>{metric.question_count}</td>
                  <td className={styles.topicMetricCorrect}>{metric.correct_count}</td>
                  <td className={styles.topicMetricIncorrect}>{metric.incorrect_count}</td>
                  <td>{metric.unanswered_count}</td><td>{metric.not_attempted_count}</td><td>{metric.unscored_count}</td>
                  <td>{metric.accuracy_percent===null?'—':metric.accuracy_percent+'%'}</td>
                  <td>{formatMarks(metric.net_marks)} / {formatMarks(metric.max_marks)}</td>
                </tr>)}</tbody>
              </table></div>}
            {microTopicPerformance.length>0&&<details className={styles.microTopicDetails}>
              <summary>{t('Show micro-topic breakdown','सूक्ष्म-विषय का विश्लेषण देखें')}</summary>
              <div className={styles.topicAnalyticsTableWrap}><table className={styles.topicAnalyticsTable}>
                <thead><tr>
                  <th scope="col">{t('Micro-topic','सूक्ष्म-विषय')}</th><th scope="col">{t('Questions','प्रश्न')}</th>
                  <th scope="col">{t('Correct','सही')}</th><th scope="col">{t('Incorrect','गलत')}</th>
                  <th scope="col">{t('Unanswered','अनुत्तरित')}</th><th scope="col">{t('Not Attempted (E)','E से छोड़े')}</th><th scope="col">{t('Not classified','वर्गीकृत नहीं')}</th><th scope="col">{t('Accuracy','सटीकता')}</th>
                  <th scope="col">{t('Net marks','शुद्ध अंक')}</th>
                </tr></thead>
                <tbody>{microTopicPerformance.map(metric=><tr key={metric.topic}>
                  <th scope="row">{metric.topic}</th><td>{metric.question_count}</td>
                  <td className={styles.topicMetricCorrect}>{metric.correct_count}</td>
                  <td className={styles.topicMetricIncorrect}>{metric.incorrect_count}</td>
                  <td>{metric.unanswered_count}</td><td>{metric.not_attempted_count}</td><td>{metric.unscored_count}</td>
                  <td>{metric.accuracy_percent===null?'—':metric.accuracy_percent+'%'}</td>
                  <td>{formatMarks(metric.net_marks)} / {formatMarks(metric.max_marks)}</td>
                </tr>)}</tbody>
              </table></div>
            </details>}
          </section>}
          {released&&<section className={styles.incorrectPracticeSection} aria-labelledby="qe-incorrect-practice-title">
            <div className={styles.resultDetailsHeading}>
              <h3 id="qe-incorrect-practice-title">{t('Learn from your mistakes','अपनी गलतियों से सीखें')}</h3>
              <p>{t('All incorrectly answered questions are collected here in one practice set. Retry them together, check the explanation, and track which mistakes you have corrected. Practice does not change your official test score or negative marking.','सभी गलत उत्तर वाले प्रश्न यहाँ एक अभ्यास सेट में साथ रखे गए हैं। उन्हें एक साथ दोबारा हल करें, व्याख्या देखें और पता करें कि कौन-सी गलतियाँ सुधर गई हैं। अभ्यास से आधिकारिक अंक या नकारात्मक अंक नहीं बदलते।')}</p>
            </div>
            <div className={styles.practiceSummaryRow}>
              <span><strong>{incorrectQuestions.length}</strong> {t('incorrect questions','गलत प्रश्न')}</span>
              <span><strong>{masteredIncorrectCount}</strong> {t('practiced correctly at least once','कम-से-कम एक बार सही अभ्यास')}</span>
              {incorrectQuestions.length>0&&<button type="button" className={styles.secondaryButton}
                onClick={()=>{setPracticeMode(value=>!value);setPracticeError('');}}
                aria-expanded={practiceMode}>
                {practiceMode?t('Close practice set','अभ्यास सेट बंद करें'):t('Practice incorrect questions','गलत प्रश्नों का अभ्यास करें')}
              </button>}
            </div>
            {incorrectQuestions.length===0
              ?<p className={styles.topicAnalyticsEmpty}>{t('Great work — there are no incorrectly answered questions in this released test.','बहुत अच्छा — इस जारी परिणाम में कोई गलत उत्तर वाला प्रश्न नहीं है।')}</p>
              :practiceMode&&<div className={styles.practiceQuestionList}>
                <div className={styles.practiceSafetyNote}>{t('This is a separate practice session. Answers here never overwrite your submitted paper.','यह अलग अभ्यास सत्र है। यहाँ दिए उत्तर आपके जमा किए गए प्रश्नपत्र को नहीं बदलेंगे।')}</div>
                {practiceError&&<div className={styles.error} role="alert">{practiceError}
                  <button type="button" className={styles.secondaryButton} disabled={practiceProgressLoading}
                    onClick={()=>{if(attempt)void loadIncorrectPracticeProgress(attempt.attempt_id).catch(e=>setPracticeError(e instanceof Error?e.message:t('Practice history could not be loaded.','अभ्यास इतिहास लोड नहीं हो सका।')));}}>
                    {t('Retry loading practice','अभ्यास दोबारा लोड करें')}
                  </button>
                </div>}
                {practiceProgressLoading
                  ?<p className={styles.topicAnalyticsEmpty}>{t('Loading your practice progress…','आपकी अभ्यास प्रगति लोड हो रही है…')}</p>
                  :incorrectQuestions.length>0&&(()=>{
                    const question=incorrectQuestions[Math.min(practiceQuestionIndex,incorrectQuestions.length-1)];
                    if(!question)return null;
                    const practiceIndex=Math.min(practiceQuestionIndex,incorrectQuestions.length-1);
                    const questionId=Number(question.attemptQuestionId);
                    const progress=incorrectPracticeProgress[questionId];
                    const practiceable=progress?.practiceable===true;
                    const checked=Object.prototype.hasOwnProperty.call(practiceFeedback,questionId);
                    const practiceCorrect=practiceFeedback[questionId]===true;
                    const questionForFeedback=checked?{...question,isCorrect:practiceCorrect}:question;
                    const topic=primaryQuestionTopic(question);
                    return (
                      <div className={styles.practiceQuestionShell}>
                      <div className={styles.practiceNavigator}>
                        <button type="button" className={styles.secondaryButton} disabled={practiceIndex===0}
                          onClick={()=>{setPracticeQuestionIndex(value=>Math.max(0,value-1));setPracticeError('');}}>
                          ← {t('Previous','पिछला')}
                        </button>
                        <div className={styles.practicePosition} aria-live="polite">
                          <strong>{t('Missed question','गलत प्रश्न')} {practiceIndex+1} / {incorrectQuestions.length}</strong>
                          <span>{t('One question at a time','एक समय में एक प्रश्न')}</span>
                        </div>
                        <button type="button" className={styles.secondaryButton} disabled={practiceIndex>=incorrectQuestions.length-1}
                          onClick={()=>{setPracticeQuestionIndex(value=>Math.min(incorrectQuestions.length-1,value+1));setPracticeError('');}}>
                          {t('Next','अगला')} →
                        </button>
                      </div>
                      <div className={styles.practiceQuestionPositionTrack} role="progressbar"
                        aria-label={t('Incorrect-question practice progress','गलत प्रश्न अभ्यास प्रगति')}
                        aria-valuemin={0} aria-valuemax={incorrectQuestions.length} aria-valuenow={practiceIndex+1}>
                        <span style={{width:((practiceIndex+1)/incorrectQuestions.length*100)+'%'}}/>
                      </div>
                      <article className={styles.practiceQuestionCard} key={questionId}>
                        <header className={styles.practiceQuestionHeader}>
                          <div><span>{t('Topic','विषय')}</span><h4>{topic}</h4></div>
                          <div className={styles.practiceProgressLabels}>
                            <span>{Number(progress?.practice_count??0)} {t('tries','प्रयास')}</span>
                            {progress?.ever_correct&&<span className={styles.practiceMastered}>{t('Corrected at least once','कम-से-कम एक बार सही')}</span>}
                          </div>
                        </header>
                        <StimulusContent question={question}/>
                        {practiceable
                          ?<QuestionContent question={questionForFeedback} response={practiceResponses[questionId]??''}
                              review={checked} disabled={checked||practiceSavingQuestionId===questionId}
                              onAnswer={value=>setPracticeResponses(old=>({...old,[questionId]:value}))}/>
                          :<><QuestionContent question={question} response={question.answer} review disabled/>
                            <p className={styles.practiceManualNote}>{t('This response type needs human grading and cannot be automatically retried. Review the released feedback instead.','इस उत्तर प्रकार के लिए मानवीय जाँच चाहिए। जारी की गई प्रतिक्रिया और व्याख्या देखें।')}</p></>}
                        {checked&&<AnswerFeedback outcome={practiceCorrect?'correct':'incorrect'}
                          title={practiceCorrect?t('Correct this time — mistake corrected!','इस बार सही — गलती सुधर गई!'):t('Not quite yet. Review the correct answer and try again.','अभी सही नहीं हुआ। सही उत्तर देखें और फिर प्रयास करें।')}
                          message={t('Practice attempt saved. Your official score is unchanged.','अभ्यास उत्तर सहेजा गया। आपके आधिकारिक अंक नहीं बदले हैं।')}
                          explanation={question.explanation||undefined}
                          explanationLabel={translateUi(locale, 'legacy.web.explanation.f09ea03b')}/>}
                        {practiceable&&<div className={styles.practiceQuestionActions}>
                          {!checked
                            ?<button type="button" className={styles.primaryButton}
                                disabled={practiceSavingQuestionId===questionId||emptyPracticeResponse(practiceResponses[questionId])}
                                onClick={()=>void submitIncorrectPracticeAnswer(question)}>
                                {practiceSavingQuestionId===questionId?t('Checking answer…','उत्तर जाँचा जा रहा है…'):t('Check answer','उत्तर जाँचें')}
                              </button>
                            :<button type="button" className={styles.secondaryButton}
                                disabled={practiceSavingQuestionId===questionId}
                                onClick={()=>{setPracticeFeedback(old=>{const next={...old};delete next[questionId];return next;});setPracticeResponses(old=>({...old,[questionId]:''}));setPracticeError('');}}>
                                {t('Try again','फिर प्रयास करें')}
                              </button>}
                        </div>}
                      </article>
                      </div>
                    );
                  })()}
              </div>}
          </section>}
          {released&&(()=>{
            const cert=certificateEligibility[Number(attempt?.attempt_id)];
            const certificateId=Number(cert?.certificate_id||0);
            return <section className={styles.certificateResultPanel} aria-live="polite">
              <div><span className={styles.eyebrow}>{translateUi(locale, 'legacy.web.certificate.ea04cb7f')}</span><h3>{translateUi(locale, 'legacy.web.certificate.for.this.result.3136e16b')}</h3>
                <p>{translateUi(locale, 'legacy.web.test.certificates.require.an.admin.cre.07390e4d')}</p>
                {cert?.subject_name && <small>{uiLanguage === 'hi' ? 'प्रमाणपत्र कोर्स:' : 'Certificate course:'} {cert.course_name || activeCourse?.display_name || (uiLanguage === 'hi' ? 'चुना गया कोर्स' : 'Selected course')} · {certificateTrackName(cert.subject_code, cert.subject_name, uiLanguage)}</small>}
              </div>
              {cert?.certificate_status==='ISSUED'&&certificateId>0?(
                <div className={styles.certificateActionLinks}>
                  <Link href={'/student/certificates?courseId='+encodeURIComponent(String(courseId || ''))+'&certificateId='+certificateId}>{translateUi(locale, 'legacy.web.view.certificate.07663aac')}</Link>
                  
                  
                  <a href={'/certificate/verify?code='+encodeURIComponent(cert?.certificate_number||'')} target="_blank" rel="noreferrer">{translateUi(locale, 'legacy.web.verify.status.8146b8bf')}</a>
                </div>
              ):cert?.certificate_status==='REVOKED'?(
                <div className={styles.certificateActionLinks}>
                  <small className={styles.certificateEligibilityHint}>{translateUi(locale, 'legacy.web.this.certificate.has.been.revoked.6ccdb9f1')}</small>
                  <a href={'/certificate/verify?code='+encodeURIComponent(cert?.certificate_number||'')} target="_blank" rel="noreferrer">{translateUi(locale, 'legacy.web.verify.status.8146b8bf')}</a>
                </div>
              ):cert?.eligible?(
                <button type="button" className={styles.certificateIssueButton}
                  disabled={issuingCertificateAttemptId!==null}
                  onClick={()=>void issueCertificateForAttempt(Number(attempt?.attempt_id))}>
                  {issuingCertificateAttemptId===Number(attempt?.attempt_id)?translateUi(locale, 'legacy.web.issuing.1efee91b'):translateUi(locale, 'legacy.web.issue.certificate.2e69c02c')}
                </button>
              ):(
                cert?.eligibility_reason!=='ADMIN_CREATED_TEST_ONLY'
                  ? <small className={styles.certificateEligibilityHint}>{certificateEligibilityMessage(cert?.eligibility_reason)}</small>
                  : null
              )}
            </section>;
          })()}
          <section className={styles.resultDetails}>
            <div className={styles.resultDetailsHeading}><h3>{translateUi(locale, 'legacy.web.question.wise.result.4d0055f4')}</h3><p>{translateUi(locale, 'legacy.web.marks.and.outcomes.are.shown.for.revie.78f6eeaf')}</p></div>
            <div className={styles.resultReviewList}>
              {current&&showingQuestionSet
                ?<div className={styles.resultReviewItem} key={'question-set-'+(current.question_set_id||current.stimulus_id)}>
                  <QuestionSetView items={currentQuestionSetItems} activeQuestionId={current.attemptQuestionId} attempt={attempt}
                    responses={{}} disabled review/>
                </div>
                :current&&(()=> {
                const question=current;
                const questionIndex=index;
                const outcome=question.isCorrect===true?translateUi(locale, 'legacy.web.correct.d01db0a2'):question.isCorrect===false?translateUi(locale, 'legacy.web.incorrect.c7d63751'):isEmpty(question.answer)?translateUi(locale, 'legacy.web.not.answered.f674e469'):translateUi(locale, 'legacy.web.reviewed.6c5656b3');
                const outcomeClass=question.isCorrect===true?styles.reviewCorrect:question.isCorrect===false?styles.reviewIncorrect:styles.reviewNeutral;
                return <article className={styles.resultReviewItem} key={question.attemptQuestionId}>
                  <section className={styles.questionPanel}>
                    <div className={styles.questionPanelTop}>
                      <span>{translateUi(locale, 'legacy.web.question.92d71f93')}{questionIndex+1} {translateUi(locale, 'legacy.web.of.b4f09a56')}{attempt.questions.length}</span>
                      <b className={outcomeClass}>{outcome} · {Number(question.awardedMarks??0)} / {Number(question.maxMarks??0)} {translateUi(locale, 'legacy.web.marks.57368a8d')}</b>
                    </div>
                    <div className={styles.questionProgress}><i style={{width:((questionIndex+1)/attempt.questions.length*100)+'%'}}/></div>
                    <QuestionMarkPolicy question={question} attempt={attempt}/>
                    <StimulusContent question={question}/>
                    <QuestionContent question={question} response={question.answer} review disabled/>
                    <AnswerFeedback
                      outcome={question.isCorrect===true?'correct':question.isCorrect===false?'incorrect':'ungraded'}
                      title={question.isCorrect===true?'✓ '+translateUi(locale, 'legacy.web.correct.d01db0a2'):question.isCorrect===false?'✕ '+translateUi(locale, 'legacy.web.incorrect.c7d63751'):isEmpty(question.answer)?translateUi(locale, 'legacy.web.not.answered.f674e469'):translateUi(locale, 'legacy.web.answer.reviewed.2ac87d1a')}
                      message={<>{translateUi(locale, 'legacy.web.marks.9797bead')}: {question.awardedMarks??0} / {question.maxMarks}{question.teacherFeedback?<> · {question.teacherFeedback}</>:null}</>}
                      explanation={question.explanation||undefined}
                      explanationLabel={translateUi(locale, 'legacy.web.explanation.f09ea03b')}
                    />
                  </section>
                </article>;
              })()}
            </div>
            {attempt.questions.length>0&&<nav className={styles.resultQuestionNav} aria-label={translateUi(locale, 'legacy.web.question.review.navigation.2c58cc47')}>
              <button type="button" className={styles.secondaryButton} disabled={index===0}
                onClick={()=>setIndex(i=>Math.max(0,i-1))}>← {translateUi(locale, 'legacy.web.previous.9320332c')}</button>
              <span>{translateUi(locale, 'legacy.web.question.85099273')}{Math.min(index+1,attempt.questions.length)} {translateUi(locale, 'legacy.web.of.ffc7a9ee')} {attempt.questions.length}</span>
              <button type="button" className={styles.primaryButton} disabled={index>=attempt.questions.length-1}
                onClick={()=>setIndex(i=>Math.min(attempt.questions.length-1,i+1))}>{translateUi(locale, 'legacy.web.next.7c68200e')} →</button>
            </nav>}
          </section>
          <div className={styles.resultActions}><button className={styles.primaryButton} type="button" onClick={closeAttempt}>{translateUi(locale, 'legacy.web.back.to.results.fb465e0f')}</button></div>
        </section>
        :(attempt.status==='AWAITING_REVIEW'||attempt.status==='GRADED')?<div className={styles.pendingResult}><span>◷</span><h2>{translateUi(locale, 'legacy.web.test.submitted.successfully.70e5c363')}</h2><p>{translateUi(locale, 'legacy.web.your.answers.are.saved.fill.in.short.a.319393e7')}</p><small>Submitted: {fmtDate(attempt.submitted_at)}</small><button className={styles.primaryButton} type="button" onClick={closeAttempt}>{translateUi(locale, 'legacy.web.back.to.tests.and.results.29805d19')}</button></div>
        :attempt.status==='ABANDONED'?<div className={styles.pendingResult}><h2>{translateUi(locale, 'legacy.web.this.attempt.is.closed.056ad0ef')}</h2><button className={styles.primaryButton} type="button" onClick={closeAttempt}>{translateUi(locale, 'legacy.web.back.to.tests.0d539e53')}</button></div>
        :attempt.status!=='IN_PROGRESS'||!current?<div className={styles.pendingResult}><h2>{translateUi(locale, 'legacy.web.this.attempt.is.closed.3b00ff63')}</h2><p>{translateUi(locale, 'legacy.web.you.cannot.return.to.the.question.navi.83bf6290')}</p><button className={styles.primaryButton} type="button" onClick={closeAttempt}>{translateUi(locale, 'legacy.web.back.to.tests.and.results.29805d19')}</button></div>
        :<div className={styles.examLayout}>
          <aside className={`${styles.questionRail} ${showQuestionNavigator?styles.questionRailExpanded:''}`}><div className={styles.questionRailHeader}><b>{translateUi(locale, 'legacy.web.questions.b5a33268')}</b><small>{answeredCount}/{attempt.questions.filter(q=>!q.isDeletedQuestion).length} {translateUi(locale, 'legacy.web.answered.f3b8dd02')}</small><button type="button" className={styles.questionRailToggle} aria-expanded={showQuestionNavigator} onClick={()=>setShowQuestionNavigator(value=>!value)}>{showQuestionNavigator?t('Hide question list','प्रश्न सूची छिपाएँ'):t('Jump to question','प्रश्न पर जाएँ')}</button></div><p className={styles.questionRailHint}>{t('Select a number to jump. Only one question is shown at a time.','किसी संख्या को चुनकर उस प्रश्न पर जाएँ। एक समय में एक ही प्रश्न दिखता है।')}</p><div className={styles.questionNumbers}>{attempt.questions.map((q,i)=><button type="button" key={q.attemptQuestionId} className={[i===index?styles.currentNumber:'',!q.isDeletedQuestion&&!isEmpty(responses[q.attemptQuestionId]??q.answer)?styles.answeredNumber:'',q.isDeletedQuestion?styles.deletedQuestionNumber:''].filter(Boolean).join(' ')} onClick={()=>{setIndex(i);setShowQuestionNavigator(false);}} aria-label={translateUi(locale, 'legacy.web.question.85099273')+(i+1)+(q.isDeletedQuestion?' · '+t('Deleted','हटाया गया'):'')} aria-current={i===index?'step':undefined}>{i+1}</button>)}</div><div className={styles.railLegend}><span><i className={styles.legendCurrent}/>{translateUi(locale, 'legacy.web.current.e19e8a40')}</span><span><i className={styles.legendAnswered}/>{translateUi(locale, 'legacy.web.answered.5531e37e')}</span></div></aside>
          <section className={styles.questionPanel}><div className={styles.questionPanelTop}><span>{translateUi(locale, 'legacy.web.question.3b02187f')} {index+1} {translateUi(locale, 'legacy.web.of.205487ae')} {attempt.questions.length}</span><b>{current.maxMarks+' '+translateUi(locale, 'legacy.web.mark.s.a8fb7e84')}</b></div><div className={styles.questionProgress}><i style={{width:((index+1)/attempt.questions.length*100)+'%'}}/></div>
            {!showingQuestionSet&&<QuestionMarkPolicy question={current} attempt={attempt}/>}
            {showingQuestionSet
              ?<QuestionSetView items={currentQuestionSetItems} activeQuestionId={current.attemptQuestionId} attempt={attempt}
                  responses={responses} disabled={submitted} onAnswer={updateResponse}/>
              :<><StimulusContent question={current}/><QuestionContent question={current} response={currentResponse} disabled={submitted} onAnswer={value=>updateResponse(current,value)}/>
                {released&&<AnswerFeedback
                  outcome={current.isCorrect===true?'correct':current.isCorrect===false?'incorrect':'ungraded'}
                  title={current.isCorrect===true?'✓ Correct':current.isCorrect===false?'✕ Incorrect':'Teacher checked'}
                  message={<>Marks: {current.awardedMarks??0} / {current.maxMarks}{current.teacherFeedback?<> · {current.teacherFeedback}</>:null}</>}
                  explanation={current.explanation||undefined}
                  explanationLabel={translateUi(locale, 'legacy.web.explanation.f09ea03b')}
                />}
              </>}
            <div className={styles.questionFooter}><span>{saving?translateUi(locale, 'legacy.web.saving.0f10a0df'):Object.keys(dirtyAnswers).length?translateUi(locale, 'legacy.web.save.pending.0d2fabc1'):translateUi(locale, 'legacy.web.saved.answers.are.preserved.689797b2')}</span><div><button type="button" className={styles.secondaryButton} disabled={index===0} onClick={()=>setIndex(i=>Math.max(0,i-1))}>← {translateUi(locale, 'legacy.web.previous.9320332c')}</button>{index<attempt.questions.length-1?<button type="button" className={styles.primaryButton} onClick={()=>setIndex(i=>Math.min(attempt.questions.length-1,i+1))}>{translateUi(locale, 'legacy.web.next.question.e339ba3c')}</button>:attempt.status==='IN_PROGRESS'?<button type="button" className={styles.primaryButton} disabled={busy} onClick={()=>setShowSubmit(true)}>{translateUi(locale, 'legacy.web.review.submit.e856cb00')}</button>:null}</div></div>
          </section>
        </div>}
        {attempt.status==='IN_PROGRESS'&&showSubmit&&<div className={styles.confirmBackdrop}><section className={styles.confirmModal}><span className={styles.eyebrow}>{translateUi(locale, 'legacy.web.final.check.eb2b8cf0')}</span><h2>{translateUi(locale, 'legacy.web.submit.this.test.2468974e')}</h2><p>You have answered {answeredCount} of {attempt.questions.length} questions. Unanswered questions will be saved as blank and marked accordingly. You cannot change answers after submission.</p><div><button type="button" className={styles.secondaryButton} onClick={()=>setShowSubmit(false)}>{translateUi(locale, 'legacy.web.keep.working.2fe8b3fa')}</button><button type="button" className={styles.primaryButton} disabled={busy} onClick={()=>void submitTest(false)}>{busy?translateUi(locale, 'legacy.web.submitting.ab455b91'):translateUi(locale, 'legacy.web.submit.test.7f5c3b03')}</button></div></section></div>}
      </>}
    </section>

    {pendingTestStart&&<div className={styles.confirmBackdrop} onClick={()=>setPendingTestStart(null)}>
      <section className={styles.confirmModal} role="dialog" aria-modal="true" aria-labelledby="qe-test-start-title"
        onClick={event=>event.stopPropagation()}>
        <span className={styles.eyebrow}>{t('EXAM INSTRUCTIONS','परीक्षा निर्देश')}</span>
        <h2 id="qe-test-start-title">{t('Before you begin','परीक्षा शुरू करने से पहले')}</h2>
        <p><strong>{pendingTestStart.title}</strong></p>
        <p>{t('This paper contains','इस प्रश्नपत्र में कुल')} <strong>{pendingTestStart.question_count}</strong> {t('questions in total.','प्रश्न हैं।')}</p>
        {/\bTRE[\s-]*3(?:\.0)?\b/i.test(pendingTestStart.title+' '+(pendingTestStart.description||''))&&<p>
          {uiLanguage==='hi'
            ?'इस TRE 3.0 प्रश्नपत्र में कुल 150 प्रश्न हैं: 40 सामान्य अध्ययन, 80 कंप्यूटर विज्ञान और 30 अर्हकारी भाषा प्रश्न। सामान्य अध्ययन और कंप्यूटर विज्ञान के अंक अलग-अलग दिखाए जाएंगे; भाषा अनुभाग अलग रहेगा और स्कोर किए गए कुल अंकों में नहीं जुड़ेगा।'
            :'The TRE 3.0 source paper contains 150 questions in total: 40 General Studies, 80 Computer Science, and 30 qualifying-language questions. General Studies and Computer Science are scored separately; the language section is shown separately and is not added to the scored total.'}
        </p>}
        {pendingTestStart.scoring_policy_code==='BPSC_TRE_4_2026'&&<p role="note">
          {uiLanguage==='hi'
            ?'BPSC TRE-4.0 मॉक: कुल 150 प्रश्न और 150 मिनट। इसमें 30 भाषा के अर्हकारी प्रश्न (कम-से-कम 9/30 आवश्यक), 40 सामान्य अध्ययन और 80 कंप्यूटर विज्ञान प्रश्न हैं। मेरिट स्कोर केवल सामान्य अध्ययन + कंप्यूटर विज्ञान के 120 अंकों में से है। सही उत्तर पर +1 अंक; गलत या खाली छोड़े गए उत्तर पर −1/3 अंक। जानबूझकर छोड़ने पर E (Not Attempted) चुनें—इस पर कोई कटौती नहीं होगी। उत्तर खाली छोड़ना E चुनने से अलग है और उस पर −1/3 अंक कटेंगे।'
            :'BPSC TRE-4.0 mock: 150 questions in 150 minutes. It has 30 qualifying Language questions (at least 9/30 required), 40 General Studies and 80 Computer Science questions. The merit score is based only on General Studies + Computer Science, out of 120. Correct: +1; wrong or truly blank: −1/3. Choose E (Not Attempted) when you intentionally skip; E has no deduction. Leaving the response empty is different from choosing E and incurs the −1/3 deduction.'}
        </p>}
        <p>{t('The timer starts when you continue. Your answers save automatically, and you can submit when you finish.','आगे बढ़ने पर समय शुरू होगा। आपके उत्तर अपने-आप सहेजे जाएंगे और पूरा होने पर आप जमा कर सकते हैं।')}</p>
        <div>
          <button type="button" className={styles.secondaryButton} onClick={()=>setPendingTestStart(null)}>{t('Cancel','रद्द करें')}</button>
          <button type="button" className={styles.primaryButton} disabled={busy} onClick={confirmTestStart}>{t('Start test','परीक्षा शुरू करें')}</button>
        </div>
      </section>
    </div>}
    {leaderboardTest&&<div className={styles.leaderboardBackdrop} onClick={closeLeaderboard}>
      <section className={styles.leaderboardModal} role="dialog" aria-modal="true" aria-labelledby="qe-leaderboard-title" onClick={event=>event.stopPropagation()}>
        <header className={styles.leaderboardHeader}>
          <div className={styles.leaderboardHeading}>
            <span className={styles.leaderboardEyebrow}>STUDENT RANKINGS</span>
            <h2 id="qe-leaderboard-title">{leaderboardData?.assessment_title||leaderboardTest.title}</h2>
            <p>{translateUi(locale, 'legacy.web.top.20.performers.higher.marks.rank.fi.31b5b0df')}</p>
          </div>
          <button type="button" className={styles.leaderboardClose} onClick={closeLeaderboard} aria-label={translateUi(locale, 'legacy.web.close.leaderboard.bc21fd7c')}>×</button>
        </header>
        {leaderboardError&&<div className={styles.leaderboardInlineError} role="alert"><span>{leaderboardError}</span><button type="button" className={styles.secondaryButton} onClick={()=>void openLeaderboard(leaderboardTest)}>{translateUi(locale, 'legacy.web.try.again.271e37a8')}</button></div>}
        {leaderboardLoading?<div className={styles.leaderboardLoading}><span className={styles.leaderboardSpinner}/><b>{translateUi(locale, 'legacy.web.preparing.the.leaderboard.079f41ea')}</b><small>{translateUi(locale, 'legacy.web.only.completed.tests.with.released.sco.bd353c93')}</small></div>
        :leaderboardData&&<>
          <div className={styles.leaderboardMetrics}>
            <div><span>{translateUi(locale, 'legacy.web.participants.206706e1')}</span><b>{leaderboardData.participant_count}</b></div>
            <div><span>{translateUi(locale, 'legacy.web.ranking.rule.4aea94a2')}</span><b>{translateUi(locale, 'legacy.web.marks.first.22616169')} <i>·</i> {translateUi(locale, 'legacy.web.time.second.2f076da4')}</b></div>
            <div><span>{translateUi(locale, 'legacy.web.displaying.887ee655')}</span><b>{Math.min(20,leaderboardData.items.length)} {translateUi(locale, 'legacy.web.of.ffc7a9ee')} {leaderboardData.participant_count}</b></div>
          </div>
          {leaderboardData.items.length===0?<div className={styles.leaderboardEmpty}><span>♛</span><h3>{translateUi(locale, 'legacy.web.the.race.starts.here.3bb5aef5')}</h3><p>{translateUi(locale, 'legacy.web.no.released.scores.are.available.for.t.827f6137')}</p></div>
          :<>
            {leaderboardData.items.length>=3&&<div className={styles.leaderboardPodium} aria-label={translateUi(locale, 'legacy.web.top.three.students.ccadc756')}>
              {[2,1,3].map(rank=>{
                const entry=leaderboardData.items.find(item=>item.rank===rank);
                if(!entry)return null;
                const podiumClass=rank===1?styles.leaderboardFirst:rank===2?styles.leaderboardSecond:styles.leaderboardThird;
                return <article key={entry.rank} className={[styles.leaderboardPodiumCard,podiumClass,entry.is_current_student?styles.leaderboardMine:''].filter(Boolean).join(' ')}>
                  <span className={styles.leaderboardMedal}>{rank===1?'♛':rank===2?'Ⅱ':'Ⅲ'}</span>
                  <span className={styles.leaderboardAvatar}>{studentInitials(entry.student_name)}</span>
                  <b className={styles.leaderboardStudentName}>{entry.student_name}</b>
                  <strong className={styles.leaderboardPodiumScore}>{formatMarks(entry.score)}<small> / {formatMarks(entry.max_score)}</small></strong>
                  <span className={styles.leaderboardTime}><i aria-hidden="true">◷</i> {clock(Math.floor(Number(entry.time_taken_seconds)||0))}</span>
                  {entry.is_current_student&&<span className={styles.leaderboardYou}>{translateUi(locale, 'legacy.web.you.5104625c')}</span>}
                </article>;
              })}
            </div>}
            {(leaderboardData.items.length<3||leaderboardData.items.some(item=>item.rank>3))&&<div className={styles.leaderboardTableWrap}>
              <table className={styles.leaderboardTable}>
                <thead><tr><th scope="col">{translateUi(locale, 'legacy.web.rank.6d8e5bba')}</th><th scope="col">{translateUi(locale, 'legacy.web.student.bd93d3aa')}</th><th scope="col">{translateUi(locale, 'legacy.web.marks.9797bead')}</th><th scope="col">{translateUi(locale, 'legacy.web.time.taken.056e615b')}</th></tr></thead>
                <tbody>{leaderboardData.items.filter(item=>leaderboardData.items.length<3||item.rank>3).map(entry=><tr key={entry.rank} className={entry.is_current_student?styles.leaderboardTableMine:''}>
                  <td><span className={styles.leaderboardRankNumber}>{String(entry.rank).padStart(2,'0')}</span></td>
                  <td><div className={styles.leaderboardStudentCell}><span className={styles.leaderboardTableAvatar}>{studentInitials(entry.student_name)}</span><b>{entry.student_name}</b>{entry.is_current_student&&<span className={styles.leaderboardYou}>{translateUi(locale, 'legacy.web.you.5104625c')}</span>}</div></td>
                  <td><strong className={styles.leaderboardTableScore}>{formatMarks(entry.score)} <small>/ {formatMarks(entry.max_score)}</small></strong></td>
                  <td><span className={styles.leaderboardTime}><i aria-hidden="true">◷</i> {clock(Math.floor(Number(entry.time_taken_seconds)||0))}</span></td>
                </tr>)}</tbody>
              </table>
            </div>}
            {leaderboardData.current_student&&leaderboardData.current_student.rank>20&&<div className={styles.leaderboardMyStanding}>
              <div><span>{translateUi(locale, 'legacy.web.your.current.position.a3b4573d')}</span><b>#{leaderboardData.current_student.rank} <small>{translateUi(locale, 'legacy.web.outside.the.top.20.f065ad68')}</small></b></div>
              <strong>{formatMarks(leaderboardData.current_student.score)} <small>/ {formatMarks(leaderboardData.current_student.max_score)} {translateUi(locale, 'legacy.web.marks.57368a8d')}</small></strong>
              <span className={styles.leaderboardTime}><i aria-hidden="true">◷</i> {clock(Math.floor(Number(leaderboardData.current_student.time_taken_seconds)||0))}</span>
            </div>}
          </>}
          <footer className={styles.leaderboardFooter}><span>{translateUi(locale, 'legacy.web.rankings.use.the.best.released.attempt.c4aab20c')}</span><button type="button" className={styles.secondaryButton} onClick={closeLeaderboard}>{translateUi(locale, 'legacy.web.close.leaderboard.bc21fd7c')}</button></footer>
        </>}
      </section>
    </div>}

  </main>;
}
