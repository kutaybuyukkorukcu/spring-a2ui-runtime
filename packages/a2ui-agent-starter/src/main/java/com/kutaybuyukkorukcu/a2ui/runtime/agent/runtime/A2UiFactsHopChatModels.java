package com.kutaybuyukkorukcu.a2ui.runtime.agent.runtime;

import java.util.ArrayList;
import java.util.List;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.context.ApplicationContext;
import org.springframework.util.StringUtils;

/**
 * Picks the {@link ChatModel} the facts hop builds its {@code ChatClient} from.
 * One model is used as-is. Several models need {@code a2ui.agent.chat-model} or
 * a bean named {@code a2UiFactsHopChatModel}.
 */
public final class A2UiFactsHopChatModels {

    public static final String DEDICATED_BEAN_NAME = "a2UiFactsHopChatModel";

    private A2UiFactsHopChatModels() {
    }

    public static ChatModel select(ApplicationContext applicationContext, String chatModelBeanName) {
        List<String> candidates = candidateNames(applicationContext);
        if (StringUtils.hasText(chatModelBeanName)) {
            if (!candidates.contains(chatModelBeanName)) {
                throw new IllegalStateException(
                        "a2ui.agent.chat-model=" + chatModelBeanName
                                + " is not a ChatModel bean. Candidates: "
                                + candidateLabel(candidates));
            }
            return applicationContext.getBean(chatModelBeanName, ChatModel.class);
        }
        if (candidates.contains(DEDICATED_BEAN_NAME)) {
            return applicationContext.getBean(DEDICATED_BEAN_NAME, ChatModel.class);
        }
        if (candidates.size() == 1) {
            return applicationContext.getBean(candidates.get(0), ChatModel.class);
        }
        if (candidates.isEmpty()) {
            throw new IllegalStateException(
                    "The facts hop needs a ChatModel. Register one ChatModel, set a2ui.agent.chat-model, "
                            + "or declare a ChatModel bean named " + DEDICATED_BEAN_NAME + ".");
        }
        throw new IllegalStateException(
                "The facts hop found several ChatModel beans and needs an explicit choice. "
                        + "Set a2ui.agent.chat-model to one bean name, or declare a ChatModel bean named "
                        + DEDICATED_BEAN_NAME + ". Candidates: " + candidateLabel(candidates));
    }

    private static List<String> candidateNames(ApplicationContext applicationContext) {
        List<String> names = new ArrayList<>();
        for (String beanName : applicationContext.getBeanNamesForType(ChatModel.class, true, false)) {
            if (!beanName.startsWith("scopedTarget.")) {
                names.add(beanName);
            }
        }
        names.sort(String::compareTo);
        return names;
    }

    private static String candidateLabel(List<String> candidates) {
        if (candidates.isEmpty()) {
            return "(none)";
        }
        return String.join(", ", candidates);
    }
}
