<#if errorCode??>
{
  "error": {
    "statusCode": ${errorCode?c},
    "message": ${errorMessage?json_string}
  }
}
<#else>
{
  "token": "${link.token?json_string}",
  "shareUrl": "${(link.token?has_content)?then(
    sysAdminParams.alfrescoScheme + '://' + sysAdminParams.alfrescoHost + ':' + sysAdminParams.alfrescoPort?c + '/' + sysAdminParams.alfrescoContext + '/service/api/secure-sharing/share-links/' + link.token,
    ''
  )}",
  "nodeRef": "${link.nodeRef?json_string}",
  "documentName": "${(link.documentName!'')?json_string}",
  "accessType": "${link.accessType?json_string}",
  "oneTimeUse": ${link.oneTimeUse?string("true","false")},
  "expiryDate": "${link.expiryDate?datetime?string("yyyy-MM-dd'T'HH:mm:ss.SSSZ")}"
}
</#if>
