package com.kutaybuyukkorukcu.a2ui.runtime.agent.runtime;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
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
        Map<String, ChatModel> models = applicationContext.getBeansOfType(ChatModel.class, false, false);
        if (StringUtils.hasText(chatModelBeanName)) {
            ChatModel named = models.get(chatModelBeanName);
            if (named == null) {
                throw new IllegalStateException(
                        "a2ui.agent.chat-model=" + chatModelBeanName
                                + " is not a ChatModel bean. Candidates: "
                                + candidateLabel(models));
            }
            return named;
        }
        if (models.containsKey(DEDICATED_BEAN_NAME)) {
            return models.get(DEDICATED_BEAN_NAME);
        }
        if (models.size() == 1) {
            return models.values().iterator().next();
        }
        if (models.isEmpty()) {
            throw new IllegalStateException(
                    "The facts hop needs a ChatModel. Register one ChatModel, set a2ui.agent.chat-model, "
                            + "or declare a ChatModel bean named " + DEDICATED_BEAN_NAME + ".");
        }
        throw new IllegalStateException(
                "The facts hop found several ChatModel beans and needs an explicit choice. "
                        + "Set a2ui.agent.chat-model to one bean name, or declare a ChatModel bean named "
                        + DEDICATED_BEAN_NAME + ". Candidates: " + candidateLabel(models));
    }

    private static String candidateLabel(Map<String, ChatModel> models) {
        if (models.isEmpty()) {
            return "(none)";
        }
        List<String> names = new ArrayList<>(models.keySet());
        names.sort(String::compareTo);
        return String.join(", ", names);
    }
}
