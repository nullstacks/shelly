import { Composition, registerRoot } from 'remotion';
import { H, Hook, W } from './Hook';
import { FPS, total } from './timeline';

registerRoot(() => <Composition id="Hook" component={Hook} fps={FPS} durationInFrames={total} width={W} height={H} />);
