import { useEffect, useState } from 'react';
import styled from 'styled-components';

import { strings } from '../../../../../../../../shared/constants';
import {
  IObfuscationEndpoint,
  parseSocketAddress,
  RelayProtocol,
  TunnelState,
} from '../../../../../../../../shared/daemon-rpc-types';
import { messages } from '../../../../../../../../shared/gettext';
import { colors } from '../../../../../../../lib/foundations';
import { useEffectEvent } from '../../../../../../../lib/utility-hooks';
import { type IConnectionReduxState } from '../../../../../../../redux/connection/reducers';
import { useSelector } from '../../../../../../../redux/store';
import { tinyText } from '../../../../../../common-styles';

interface Endpoint {
  ip: string;
  port: number;
  protocol: RelayProtocol;
}

const StyledConnectionDetailsHeading = styled.h2(tinyText, {
  margin: '0 0 4px',
  fontSize: '10px',
  lineHeight: '15px',
  color: colors.whiteAlpha60,
});

const StyledConnectionDetailsContainer = styled.div({
  marginTop: '16px',
  marginBottom: '16px',
});

const StyledIpTable = styled.div({
  display: 'grid',
  gridTemplateColumns: 'minmax(48px, min-content) auto',
});

const StyledIpLabelContainer = styled.div({
  display: 'flex',
  flexDirection: 'column',
});

const StyledConnectionDetailsLabel = styled.span(tinyText, {
  display: 'block',
  color: colors.white,
  fontWeight: '400',
  minHeight: '1em',
});

const StyledConnectionDetailsTitle = styled(StyledConnectionDetailsLabel)({
  color: colors.whiteAlpha60,
  whiteSpace: 'nowrap',
});

export function ConnectionDetails() {
  const reduxConnection = useSelector((state) => state.connection);
  const [connection, setConnection] = useState(reduxConnection);

  const tunnelState = connection.status;

  // TODO: Remove the use of useEffectEvent. This is used as an escape hatch
  // in order to be able to continue setting state from a useEffect without
  // lint errors.
  //
  // The entire logic should be rewritten to no longer depend on setting
  // state from an effect.
  const setConnectionEffectEvent = useEffectEvent((value: IConnectionReduxState) => {
    setConnection(value);
  });

  useEffect(() => {
    if (
      reduxConnection.status.state === 'connected' ||
      reduxConnection.status.state === 'connecting'
    ) {
      setConnectionEffectEvent(reduxConnection);
    }
  }, [reduxConnection, tunnelState.state]);

  const entry = getEntryPoint(tunnelState);

  const showDetails = tunnelState.state === 'connected' || tunnelState.state === 'connecting';
  const hasEntry = showDetails && entry !== undefined;

  return (
    <StyledConnectionDetailsContainer>
      <StyledConnectionDetailsHeading>
        {messages.pgettext('connect-view', 'Connection details')}
      </StyledConnectionDetailsHeading>
      <StyledConnectionDetailsLabel data-testid="tunnel-protocol">
        {showDetails && tunnelState.details !== undefined && strings.wireguard}
      </StyledConnectionDetailsLabel>
      <StyledIpTable>
        <StyledConnectionDetailsTitle>
          {messages.pgettext('connection-info', 'In')}
        </StyledConnectionDetailsTitle>
        <StyledConnectionDetailsLabel data-testid="in-ip">
          {hasEntry ? `${entry.ip}:${entry.port} ${entry.protocol.toUpperCase()}` : ''}
        </StyledConnectionDetailsLabel>
        <StyledConnectionDetailsTitle>
          {messages.pgettext('connection-info', 'Out')}
        </StyledConnectionDetailsTitle>
        <StyledIpLabelContainer>
          {connection.ipv4 && (
            <StyledConnectionDetailsLabel data-testid="out-ip">
              {connection.ipv4}
            </StyledConnectionDetailsLabel>
          )}
          {connection.ipv6 && (
            <StyledConnectionDetailsLabel data-testid="out-ip">
              {connection.ipv6}
            </StyledConnectionDetailsLabel>
          )}
        </StyledIpLabelContainer>
      </StyledIpTable>
    </StyledConnectionDetailsContainer>
  );
}

function getEntryPoint(tunnelState: TunnelState): Endpoint | undefined {
  if (
    (tunnelState.state !== 'connected' && tunnelState.state !== 'connecting') ||
    tunnelState.details === undefined
  ) {
    return undefined;
  }

  // The obfuscation endpoint is the actual first hop, also when connecting directly (in which
  // case it matches the tunnel endpoint address). While connecting with a multiplexer that has
  // several candidates we don't know which one will be used, so leave the field empty instead of
  // showing an address that may not be used.
  return soleObfuscationEndpoint(tunnelState.details.obfuscation);
}

function soleObfuscationEndpoint(obfuscation: IObfuscationEndpoint[]): Endpoint | undefined {
  if (obfuscation.length !== 1) {
    return undefined;
  }

  const transport = obfuscation[0];
  const socketAddr = parseSocketAddress(transport.address);

  return {
    ip: socketAddr.host,
    port: socketAddr.port,
    protocol: transport.protocol,
  };
}
