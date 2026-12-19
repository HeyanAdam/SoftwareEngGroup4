package com.group4.kaoyan.platform.messaging;

import org.springframework.amqp.core.Binding;
import org.springframework.amqp.core.BindingBuilder;
import org.springframework.amqp.core.DirectExchange;
import org.springframework.amqp.core.Queue;
import org.springframework.amqp.core.QueueBuilder;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * RabbitMQ 拓扑：业务直连交换机 + 文档解析队列 + 死信交换机/队列。
 *
 * <p>文档解析队列带 {@code x-dead-letter-exchange}，消费重试超过上限后 reject 进死信，
 * 不再无限 requeue。旧队列 {@code doc_parse_queue} 已弃用，可在 broker 上手工删除。</p>
 */
@Configuration
public class RabbitTopologyConfig {
    public static final String EXCHANGE = "kaoyan.direct";

    // 文档自带测试队列
    public static final String TEST_QUEUE = "foundation.test.queue";
    public static final String TEST_ROUTING_KEY = "foundation.test";

    // 文档解析业务队列（新队列名，带死信参数；旧 doc_parse_queue 不再声明）
    public static final String DOC_PARSE_QUEUE = "kaoyan.doc.parse.queue";
    public static final String DOC_PARSE_ROUTING_KEY = "doc.parse.task";
    public static final String DOC_PARSE_RETRY_QUEUE = "kaoyan.doc.parse.retry.queue";
    public static final String DOC_PARSE_RETRY_ROUTING_KEY = "doc.parse.retry";
    public static final int DOC_PARSE_RETRY_TTL_MILLIS = 30_000;

    // 聊天回答队列（A-2）：带死信；失败先进延迟重试队列，30 秒后回到业务交换机
    public static final String CHAT_ANSWER_QUEUE = "kaoyan.chat.answer.queue";
    public static final String CHAT_ANSWER_ROUTING_KEY = "chat.answer.task";
    public static final String CHAT_RETRY_QUEUE = "kaoyan.chat.answer.retry.queue";
    public static final String CHAT_RETRY_ROUTING_KEY = "chat.answer.retry";
    public static final String CHAT_DLQ = "kaoyan.chat.answer.dlq";
    public static final String CHAT_DLQ_ROUTING_KEY = "chat.answer.dead";
    /** 重试队列消息 TTL：30 秒 */
    public static final int CHAT_RETRY_TTL_MILLIS = 30_000;

    // 全文搜索索引同步队列（A）：失败走延迟重试/死信
    public static final String SEARCH_INDEX_QUEUE = "kaoyan.search.index.queue";
    public static final String SEARCH_INDEX_ROUTING_KEY = "search.index.task";
    public static final String SEARCH_RETRY_QUEUE = "kaoyan.search.index.retry.queue";
    public static final String SEARCH_RETRY_ROUTING_KEY = "search.index.retry";
    public static final String SEARCH_DLQ = "kaoyan.search.index.dlq";
    public static final String SEARCH_DLQ_ROUTING_KEY = "search.index.dead";
    public static final int SEARCH_RETRY_TTL_MILLIS = 30_000;

    // 拍照搜题：图片识别队列（失败 30 秒延迟重试，超限进死信）
    public static final String IMAGE_QUESTION_QUEUE = "kaoyan.image.question.queue";
    public static final String IMAGE_QUESTION_ROUTING_KEY = "image.question.task";
    public static final String IMAGE_QUESTION_RETRY_QUEUE = "kaoyan.image.question.retry.queue";
    public static final String IMAGE_QUESTION_RETRY_ROUTING_KEY = "image.question.retry";
    public static final String IMAGE_QUESTION_DLQ = "kaoyan.image.question.dlq";
    public static final String IMAGE_QUESTION_DLQ_ROUTING_KEY = "image.question.dead";
    public static final int IMAGE_QUESTION_RETRY_TTL_MILLIS = 30_000;

    // 复试训练：面试作答分析队列（失败 30 秒延迟重试，超限进死信）
    public static final String INTERVIEW_ANALYZE_QUEUE = "kaoyan.interview.analyze.queue";
    public static final String INTERVIEW_ANALYZE_ROUTING_KEY = "interview.analyze.task";
    public static final String INTERVIEW_ANALYZE_RETRY_QUEUE = "kaoyan.interview.analyze.retry";
    public static final String INTERVIEW_ANALYZE_RETRY_ROUTING_KEY = "interview.analyze.retry";
    public static final String INTERVIEW_ANALYZE_DLQ = "kaoyan.interview.analyze.dlq";
    public static final String INTERVIEW_ANALYZE_DLQ_ROUTING_KEY = "interview.analyze.dead";
    public static final int INTERVIEW_ANALYZE_RETRY_TTL_MILLIS = 30_000;

    // 死信
    public static final String DLX_EXCHANGE = "kaoyan.dlx";
    public static final String DLQ_QUEUE = "kaoyan.doc.parse.dlq";
    public static final String DLQ_ROUTING_KEY = "doc.parse.dead";


    @Bean
    public DirectExchange kaoyanExchange() {
        return new DirectExchange(EXCHANGE);
    }

    /** DLX 必须先声明，队列参数引用它才不会报 not_found。 */
    @Bean
    public DirectExchange kaoyanDlxExchange() {
        return new DirectExchange(DLX_EXCHANGE);
    }

    @Bean
    public Queue foundationTestQueue() {
        return new Queue(TEST_QUEUE);
    }

    @Bean
    public Queue docParseQueue() {
        return QueueBuilder.durable(DOC_PARSE_QUEUE)
                .withArgument("x-dead-letter-exchange", DLX_EXCHANGE)
                .withArgument("x-dead-letter-routing-key", DLQ_ROUTING_KEY)
                .build();
    }

    @Bean
    public Queue docParseDeadLetterQueue() {
        return new Queue(DLQ_QUEUE);
    }

    /** 文档解析失败 → 停留 30 秒 → 回到 kaoyan.direct/doc.parse.task。 */
    @Bean
    public Queue docParseRetryQueue() {
        return QueueBuilder.durable(DOC_PARSE_RETRY_QUEUE)
                .withArgument("x-message-ttl", DOC_PARSE_RETRY_TTL_MILLIS)
                .withArgument("x-dead-letter-exchange", EXCHANGE)
                .withArgument("x-dead-letter-routing-key", DOC_PARSE_ROUTING_KEY)
                .build();
    }

    @Bean
    public Binding foundationTestBinding(Queue foundationTestQueue, DirectExchange kaoyanExchange) {
        return BindingBuilder
                .bind(foundationTestQueue)
                .to(kaoyanExchange)
                .with(TEST_ROUTING_KEY);
    }

    @Bean
    public Binding docParseBinding(Queue docParseQueue, DirectExchange kaoyanExchange) {
        return BindingBuilder
                .bind(docParseQueue)
                .to(kaoyanExchange)
                .with(DOC_PARSE_ROUTING_KEY);
    }

    @Bean
    public Binding docParseRetryBinding(Queue docParseRetryQueue, DirectExchange kaoyanDlxExchange) {
        return BindingBuilder.bind(docParseRetryQueue).to(kaoyanDlxExchange)
                .with(DOC_PARSE_RETRY_ROUTING_KEY);
    }

    @Bean
    public Binding docParseDeadLetterBinding(Queue docParseDeadLetterQueue, DirectExchange kaoyanDlxExchange) {
        return BindingBuilder
                .bind(docParseDeadLetterQueue)
                .to(kaoyanDlxExchange)
                .with(DLQ_ROUTING_KEY);
    }

    @Bean
    public Queue chatAnswerQueue() {
        return QueueBuilder.durable(CHAT_ANSWER_QUEUE)
                .withArgument("x-dead-letter-exchange", DLX_EXCHANGE)
                .withArgument("x-dead-letter-routing-key", CHAT_DLQ_ROUTING_KEY)
                .build();
    }

    @Bean
    public Queue chatAnswerDeadLetterQueue() {
        return new Queue(CHAT_DLQ);
    }

    /**
     * 延迟重试队列：消息在这里滞留 30 秒，到期由 x-dead-letter-* 重新投回
     * {@code kaoyan.direct / chat.answer.task}，形成"失败 → 等待 → 重试"闭环。
     */
    @Bean
    public Queue chatAnswerRetryQueue() {
        return QueueBuilder.durable(CHAT_RETRY_QUEUE)
                .withArgument("x-message-ttl", CHAT_RETRY_TTL_MILLIS)
                .withArgument("x-dead-letter-exchange", EXCHANGE)
                .withArgument("x-dead-letter-routing-key", CHAT_ANSWER_ROUTING_KEY)
                .build();
    }

    @Bean
    public Binding chatAnswerBinding(Queue chatAnswerQueue, DirectExchange kaoyanExchange) {
        return BindingBuilder.bind(chatAnswerQueue).to(kaoyanExchange).with(CHAT_ANSWER_ROUTING_KEY);
    }

    @Bean
    public Binding chatAnswerRetryBinding(Queue chatAnswerRetryQueue, DirectExchange kaoyanDlxExchange) {
        return BindingBuilder.bind(chatAnswerRetryQueue).to(kaoyanDlxExchange).with(CHAT_RETRY_ROUTING_KEY);
    }

    @Bean
    public Binding chatAnswerDeadLetterBinding(Queue chatAnswerDeadLetterQueue, DirectExchange kaoyanDlxExchange) {
        return BindingBuilder.bind(chatAnswerDeadLetterQueue).to(kaoyanDlxExchange).with(CHAT_DLQ_ROUTING_KEY);
    }

    // ---------- 拍照搜题图片识别 ----------

    @Bean
    public Queue imageQuestionQueue() {
        return QueueBuilder.durable(IMAGE_QUESTION_QUEUE)
                .withArgument("x-dead-letter-exchange", DLX_EXCHANGE)
                .withArgument("x-dead-letter-routing-key", IMAGE_QUESTION_DLQ_ROUTING_KEY)
                .build();
    }

    @Bean
    public Queue imageQuestionDeadLetterQueue() {
        return new Queue(IMAGE_QUESTION_DLQ);
    }

    /** 失败 → 停留 30 秒 → 回到 kaoyan.direct/image.question.task。 */
    @Bean
    public Queue imageQuestionRetryQueue() {
        return QueueBuilder.durable(IMAGE_QUESTION_RETRY_QUEUE)
                .withArgument("x-message-ttl", IMAGE_QUESTION_RETRY_TTL_MILLIS)
                .withArgument("x-dead-letter-exchange", EXCHANGE)
                .withArgument("x-dead-letter-routing-key", IMAGE_QUESTION_ROUTING_KEY)
                .build();
    }

    @Bean
    public Binding imageQuestionBinding(Queue imageQuestionQueue, DirectExchange kaoyanExchange) {
        return BindingBuilder.bind(imageQuestionQueue).to(kaoyanExchange).with(IMAGE_QUESTION_ROUTING_KEY);
    }

    @Bean
    public Binding imageQuestionRetryBinding(Queue imageQuestionRetryQueue, DirectExchange kaoyanDlxExchange) {
        return BindingBuilder.bind(imageQuestionRetryQueue).to(kaoyanDlxExchange)
                .with(IMAGE_QUESTION_RETRY_ROUTING_KEY);
    }

    @Bean
    public Binding imageQuestionDeadLetterBinding(Queue imageQuestionDeadLetterQueue,
                                                  DirectExchange kaoyanDlxExchange) {
        return BindingBuilder.bind(imageQuestionDeadLetterQueue).to(kaoyanDlxExchange)
                .with(IMAGE_QUESTION_DLQ_ROUTING_KEY);
    }

    // ---------- 复试训练作答分析 ----------

    @Bean
    public Queue interviewAnalyzeQueue() {
        return QueueBuilder.durable(INTERVIEW_ANALYZE_QUEUE)
                .withArgument("x-dead-letter-exchange", DLX_EXCHANGE)
                .withArgument("x-dead-letter-routing-key", INTERVIEW_ANALYZE_DLQ_ROUTING_KEY)
                .build();
    }

    @Bean
    public Queue interviewAnalyzeDeadLetterQueue() {
        return new Queue(INTERVIEW_ANALYZE_DLQ);
    }

    /** 失败 → 停留 30 秒 → 回到 kaoyan.direct/interview.analyze.task。 */
    @Bean
    public Queue interviewAnalyzeRetryQueue() {
        return QueueBuilder.durable(INTERVIEW_ANALYZE_RETRY_QUEUE)
                .withArgument("x-message-ttl", INTERVIEW_ANALYZE_RETRY_TTL_MILLIS)
                .withArgument("x-dead-letter-exchange", EXCHANGE)
                .withArgument("x-dead-letter-routing-key", INTERVIEW_ANALYZE_ROUTING_KEY)
                .build();
    }

    @Bean
    public Binding interviewAnalyzeBinding(Queue interviewAnalyzeQueue, DirectExchange kaoyanExchange) {
        return BindingBuilder.bind(interviewAnalyzeQueue).to(kaoyanExchange)
                .with(INTERVIEW_ANALYZE_ROUTING_KEY);
    }

    @Bean
    public Binding interviewAnalyzeRetryBinding(Queue interviewAnalyzeRetryQueue,
                                                DirectExchange kaoyanDlxExchange) {
        return BindingBuilder.bind(interviewAnalyzeRetryQueue).to(kaoyanDlxExchange)
                .with(INTERVIEW_ANALYZE_RETRY_ROUTING_KEY);
    }

    @Bean
    public Binding interviewAnalyzeDeadLetterBinding(Queue interviewAnalyzeDeadLetterQueue,
                                                     DirectExchange kaoyanDlxExchange) {
        return BindingBuilder.bind(interviewAnalyzeDeadLetterQueue).to(kaoyanDlxExchange)
                .with(INTERVIEW_ANALYZE_DLQ_ROUTING_KEY);
    }

    // ---------- 搜索索引同步 ----------

    @Bean
    public Queue searchIndexQueue() {
        return QueueBuilder.durable(SEARCH_INDEX_QUEUE)
                .withArgument("x-dead-letter-exchange", DLX_EXCHANGE)
                .withArgument("x-dead-letter-routing-key", SEARCH_DLQ_ROUTING_KEY)
                .build();
    }

    @Bean
    public Queue searchIndexDeadLetterQueue() {
        return new Queue(SEARCH_DLQ);
    }

    /** 失败 → 在此停留 30 秒 → 回到 kaoyan.direct/search.index.task。 */
    @Bean
    public Queue searchIndexRetryQueue() {
        return QueueBuilder.durable(SEARCH_RETRY_QUEUE)
                .withArgument("x-message-ttl", SEARCH_RETRY_TTL_MILLIS)
                .withArgument("x-dead-letter-exchange", EXCHANGE)
                .withArgument("x-dead-letter-routing-key", SEARCH_INDEX_ROUTING_KEY)
                .build();
    }

    @Bean
    public Binding searchIndexBinding(Queue searchIndexQueue, DirectExchange kaoyanExchange) {
        return BindingBuilder.bind(searchIndexQueue).to(kaoyanExchange).with(SEARCH_INDEX_ROUTING_KEY);
    }

    @Bean
    public Binding searchIndexRetryBinding(Queue searchIndexRetryQueue, DirectExchange kaoyanDlxExchange) {
        return BindingBuilder.bind(searchIndexRetryQueue).to(kaoyanDlxExchange).with(SEARCH_RETRY_ROUTING_KEY);
    }

    @Bean
    public Binding searchIndexDeadLetterBinding(Queue searchIndexDeadLetterQueue, DirectExchange kaoyanDlxExchange) {
        return BindingBuilder.bind(searchIndexDeadLetterQueue).to(kaoyanDlxExchange).with(SEARCH_DLQ_ROUTING_KEY);
    }
}
