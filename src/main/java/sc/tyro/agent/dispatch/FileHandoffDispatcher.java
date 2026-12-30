package sc.tyro.agent.dispatch;

import org.springframework.stereotype.Component;
import sc.tyro.agent.model.DispatchMode;

@Component
public class FileHandoffDispatcher implements AgentDispatcher {

    @Override
    public DispatchMode mode() {
        return DispatchMode.FILE;
    }

    @Override
    public DispatchResult dispatch(DispatchRequest request) {
        return new DispatchResult(
                true,
                0,
                "Handoff artifacts ready at " + request.handoffFile()
        );
    }
}
