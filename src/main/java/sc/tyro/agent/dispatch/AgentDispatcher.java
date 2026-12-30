package sc.tyro.agent.dispatch;

import sc.tyro.agent.model.DispatchMode;

public interface AgentDispatcher {

    DispatchMode mode();

    DispatchResult dispatch(DispatchRequest request);
}
