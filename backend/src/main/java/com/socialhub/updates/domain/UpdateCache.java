package com.socialhub.updates.domain;

import java.util.Optional;
import org.jmolecules.architecture.hexagonal.SecondaryPort;

/** La última comprobación, para no preguntar a GitHub más de una vez al día aunque se reinicie SocialHub. */
@SecondaryPort
public interface UpdateCache {

    Optional<UpdateCheck> load();

    void save(UpdateCheck checked);
}
