import styled from 'styled-components';

import { Colors, colors, ColorVariables } from '../../foundations';
import { Container } from '../container';
import { Flex, FlexProps } from '../flex';
import { ViewContent } from './components';

export type ViewProps = FlexProps & {
  backgroundColor?: Colors;
};

export const StyledView = styled(Flex)<{ $backgroundColor?: ColorVariables }>`
  height: 100vh;
  width: 100vw;
  overflow: hidden;
  box-sizing: border-box;
  background-color: ${({ $backgroundColor }) => $backgroundColor || undefined};
`;

function View({ backgroundColor = 'blue', ...props }: ViewProps) {
  return (
    <StyledView
      tabIndex={-1}
      $backgroundColor={colors[backgroundColor]}
      flexDirection="column"
      {...props}
    />
  );
}

const ViewNamespace = Object.assign(View, {
  Content: ViewContent,
  Container: Container,
});

export { ViewNamespace as View };
